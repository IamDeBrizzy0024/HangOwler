// Browser-native WebRTC 1:1 calling. Signalling goes through the Worker:
//   outgoing: POST /api/conversations/:id/call-signal  (membership + recipient checks happen server-side)
//   incoming: WebSocket /api/calls/live                 (per-user inbox, tagged with the verified user id)
// Media flows peer-to-peer. Only free public STUN is configured: there is no TURN relay, so a pair of
// peers behind strict/symmetric NATs (some mobile carriers, some corporate networks) may fail to connect.

export type CallMedia = "audio" | "video";
export type CallPhase = "idle" | "calling" | "ringing" | "connecting" | "connected" | "reconnecting" | "ended";
export type CallErrorCode =
  | "permission-denied" | "no-device" | "device-busy" | "insecure" | "unsupported"
  | "offline" | "no-answer" | "rejected" | "busy" | "connection-failed" | "signalling-failed" | "peer-left";

export interface CallState {
  phase: CallPhase;
  callId: string | null;
  conversationId: string | null;
  peerId: string | null;
  peerName: string;
  media: CallMedia;
  direction: "outgoing" | "incoming" | null;
  muted: boolean;
  cameraOff: boolean;
  canSwitchCamera: boolean;
  connectedAt: number | null;
  error: CallErrorCode | null;
  localStream: MediaStream | null;
  remoteStream: MediaStream | null;
}

interface InboundSignal {
  kind: "call-signal";
  conversationId: string;
  senderId: string;
  senderName?: string;
  signal: { type: string; callId: string; sdp?: string; media?: CallMedia; candidate?: RTCIceCandidateInit };
}

export const ICE_SERVERS: RTCIceServer[] = [{ urls: ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"] }];
const RING_TIMEOUT_MS = 45_000;
const RECONNECT_GRACE_MS = 8_000;

const idle = (): CallState => ({
  phase: "idle", callId: null, conversationId: null, peerId: null, peerName: "", media: "audio", direction: null,
  muted: false, cameraOff: false, canSwitchCamera: false, connectedAt: null, error: null, localStream: null, remoteStream: null
});

export function newCallId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(12));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

/** Map a getUserMedia failure to one of our user-facing error codes. */
export function mediaErrorCode(error: unknown): CallErrorCode {
  const name = (error as { name?: string } | null)?.name ?? "";
  if (name === "NotAllowedError" || name === "SecurityError" || name === "PermissionDeniedError") return "permission-denied";
  if (name === "NotFoundError" || name === "OverconstrainedError" || name === "DevicesNotFoundError") return "no-device";
  if (name === "NotReadableError" || name === "AbortError" || name === "TrackStartError") return "device-busy";
  return "unsupported";
}

export class CallController {
  private state: CallState = idle();
  private listeners = new Set<(state: CallState) => void>();
  private inboxListeners = new Set<(connected: boolean) => void>();
  private inboxConnected = false;
  private pc: RTCPeerConnection | null = null;
  private inbox: WebSocket | null = null;
  private inboxWanted = false;
  private inboxRetry: ReturnType<typeof setTimeout> | undefined;
  private inboxAttempts = 0;
  private pendingOffer: string | null = null;
  private pendingCandidates: RTCIceCandidateInit[] = [];
  private ringTimer: ReturnType<typeof setTimeout> | undefined;
  private reconnectTimer: ReturnType<typeof setTimeout> | undefined;
  private facing: "user" | "environment" = "user";
  private endedReset: ReturnType<typeof setTimeout> | undefined;
  private busyReplied = new Set<string>();

  private readonly deps: { fetchImpl?: typeof fetch; wsFactory?: (url: string) => WebSocket };
  constructor(deps: { fetchImpl?: typeof fetch; wsFactory?: (url: string) => WebSocket } = {}) { this.deps = deps; }

  // ── subscription ───────────────────────────────────────────────────────────
  subscribe(listener: (state: CallState) => void): () => void {
    this.listeners.add(listener); listener(this.state);
    return () => { this.listeners.delete(listener); };
  }
  getState(): CallState { return this.state; }
  subscribeInbox(listener: (connected: boolean) => void): () => void {
    this.inboxListeners.add(listener);
    listener(this.inboxOpen);
    return () => { this.inboxListeners.delete(listener); };
  }
  private setInboxConnected(connected: boolean) {
    if (connected === this.inboxConnected) return;
    this.inboxConnected = connected;
    this.inboxListeners.forEach((listener) => listener(connected));
  }
  private set(patch: Partial<CallState>) { this.state = { ...this.state, ...patch }; this.listeners.forEach((l) => l(this.state)); }

  // ── inbox socket (incoming calls) ──────────────────────────────────────────
  startInbox(): void {
    this.inboxWanted = true;
    if (this.inbox && this.inbox.readyState <= 1) return;
    const scheme = window.location.protocol === "https:" ? "wss:" : "ws:";
    const url = `${scheme}//${window.location.host}/api/calls/live`;
    const socket = this.deps.wsFactory ? this.deps.wsFactory(url) : new WebSocket(url, ["hangowler"]);
    this.inbox = socket;
    socket.onopen = () => {
      if (this.inbox !== socket || !this.inboxWanted) return;
      this.inboxAttempts = 0;
      this.setInboxConnected(true);
    };
    socket.onmessage = (event) => { try { this.onSignal(JSON.parse(String(event.data)) as InboundSignal); } catch { /* ignore malformed frames */ } };
    socket.onclose = () => {
      if (this.inbox === socket) this.inbox = null;
      this.setInboxConnected(false);
      if (!this.inboxWanted) return;
      const delay = Math.min(30_000, 1000 * 2 ** this.inboxAttempts++);
      this.inboxRetry = setTimeout(() => this.startInbox(), delay);
    };
    socket.onerror = () => { try { socket.close(); } catch { /* already closing */ } };
  }
  stopInbox(): void {
    this.inboxWanted = false;
    clearTimeout(this.inboxRetry);
    const socket = this.inbox; this.inbox = null;
    this.setInboxConnected(false);
    try { socket?.close(); } catch { /* ignore */ }
  }
  get inboxOpen(): boolean { return this.inboxConnected && this.inbox?.readyState === 1; }

  // ── signalling out ─────────────────────────────────────────────────────────
  private async send(signal: Record<string, unknown>, conversationId = this.state.conversationId, peerId = this.state.peerId): Promise<number> {
    if (!conversationId || !peerId) throw new Error("no peer");
    const doFetch = this.deps.fetchImpl ?? fetch;
    const url = `/api/conversations/${conversationId}/call-signal`;
    const init: RequestInit = {
      method: "POST", credentials: "same-origin", headers: { "content-type": "application/json" },
      body: JSON.stringify({ targetId: peerId, signal })
    };
    // A recipient can be online while their call inbox is briefly reconnecting
    // (mobile network hand-off, app resume, or WebSocket reconnect). A zero
    // delivery on the first offer is not proof that the person is offline.
    // Retry the same call id briefly before showing the offline state.
    const attempts = signal.type === "offer" ? 7 : 1;
    for (let attempt = 0; attempt < attempts; attempt++) {
      const response = await doFetch(url, init);
      if (!response.ok) throw new Error(`signal ${response.status}`);
      const data = await response.json().catch(() => ({})) as { delivered?: number };
      const delivered = Number(data.delivered) || 0;
      if (delivered > 0 || attempt === attempts - 1) return delivered;
      await new Promise((resolve) => setTimeout(resolve, 400));
    }
    return 0;
  }
  private sendQuiet(signal: Record<string, unknown>, conversationId?: string | null, peerId?: string | null) {
    void this.send(signal, conversationId ?? this.state.conversationId, peerId ?? this.state.peerId).catch(() => undefined);
  }

  // ── local media ────────────────────────────────────────────────────────────
  private async openMedia(media: CallMedia): Promise<MediaStream> {
    if (!window.isSecureContext) throw Object.assign(new Error("insecure"), { code: "insecure" });
    if (!navigator.mediaDevices?.getUserMedia || typeof RTCPeerConnection === "undefined") throw Object.assign(new Error("unsupported"), { code: "unsupported" });
    return navigator.mediaDevices.getUserMedia({
      audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
      video: media === "video" ? { facingMode: this.facing, width: { ideal: 960 }, height: { ideal: 540 } } : false
    });
  }
  private async detectCameraSwitch(media: CallMedia) {
    if (media !== "video") return;
    try {
      const devices = await navigator.mediaDevices.enumerateDevices();
      this.set({ canSwitchCamera: devices.filter((d) => d.kind === "videoinput").length > 1 });
    } catch { /* leave false */ }
  }

  private failToStart(error: unknown) {
    // DOMException also exposes a numeric legacy `code` (often 0). Only trust
    // our own string error codes; otherwise classify the browser error by name.
    const suppliedCode = (error as { code?: unknown } | null)?.code;
    const knownCodes: CallErrorCode[] = [
      "permission-denied", "no-device", "device-busy", "insecure", "unsupported",
      "offline", "no-answer", "rejected", "busy", "connection-failed", "signalling-failed", "peer-left"
    ];
    const code = typeof suppliedCode === "string" && knownCodes.includes(suppliedCode as CallErrorCode)
      ? suppliedCode as CallErrorCode
      : mediaErrorCode(error);
    this.finish(code, false);
  }

  private buildPeer(stream: MediaStream): RTCPeerConnection {
    const pc = new RTCPeerConnection({ iceServers: ICE_SERVERS });
    this.pc = pc;
    const remote = new MediaStream();
    this.set({ remoteStream: remote });
    stream.getTracks().forEach((track) => pc.addTrack(track, stream));
    pc.ontrack = (event) => {
      if (!remote.getTracks().includes(event.track)) remote.addTrack(event.track);
      this.set({ remoteStream: remote });
    };
    pc.onicecandidate = (event) => {
      if (!event.candidate || !this.state.callId) return;
      const c = event.candidate.toJSON();
      this.sendQuiet({ type: "ice-candidate", callId: this.state.callId, candidate: { candidate: c.candidate ?? "", sdpMid: c.sdpMid ?? null, sdpMLineIndex: c.sdpMLineIndex ?? null } });
    };
    pc.onconnectionstatechange = () => this.onConnectionState(pc);
    return pc;
  }

  private onConnectionState(pc: RTCPeerConnection) {
    if (pc !== this.pc) return;
    const s = pc.connectionState;
    if (s === "connected") {
      clearTimeout(this.reconnectTimer);
      this.set({ phase: "connected", connectedAt: this.state.connectedAt ?? Date.now() });
    } else if (s === "disconnected") {
      if (this.state.phase === "connected" || this.state.phase === "reconnecting") {
        this.set({ phase: "reconnecting" });
        clearTimeout(this.reconnectTimer);
        this.reconnectTimer = setTimeout(() => void this.restartIce(), 2000);
      }
    } else if (s === "failed") {
      if (this.state.phase === "connected" || this.state.phase === "reconnecting") {
        this.set({ phase: "reconnecting" });
        void this.restartIce();
        clearTimeout(this.reconnectTimer);
        this.reconnectTimer = setTimeout(() => { if (this.pc === pc && pc.connectionState !== "connected") this.endCall("connection-failed"); }, RECONNECT_GRACE_MS);
      } else this.endCall("connection-failed");
    }
  }

  /** Only the caller renegotiates (ICE restart), which avoids offer glare. */
  private async restartIce() {
    const pc = this.pc;
    if (!pc || this.state.direction !== "outgoing" || !this.state.callId || pc.signalingState !== "stable") return;
    try {
      const offer = await pc.createOffer({ iceRestart: true });
      await pc.setLocalDescription(offer);
      await this.send({ type: "offer", callId: this.state.callId, media: this.state.media, sdp: offer.sdp });
    } catch { /* the grace timer ends the call if this never recovers */ }
  }

  // ── public call actions ────────────────────────────────────────────────────
  async startCall(conversationId: string, peerId: string, peerName: string, media: CallMedia): Promise<void> {
    if (this.state.phase !== "idle" && this.state.phase !== "ended") return;
    clearTimeout(this.endedReset);
    this.pendingCandidates = [];
    const callId = newCallId();
    this.state = { ...idle(), phase: "calling", callId, conversationId, peerId, peerName, media, direction: "outgoing" };
    this.set({});
    try {
      const stream = await this.openMedia(media);
      if (this.state.callId !== callId) { stream.getTracks().forEach((t) => t.stop()); return; } // cancelled while the permission prompt was open
      this.set({ localStream: stream });
      void this.detectCameraSwitch(media);
      const pc = this.buildPeer(stream);
      const offer = await pc.createOffer();
      await pc.setLocalDescription(offer);
      const delivered = await this.send({ type: "offer", callId, media, sdp: offer.sdp });
      if (this.state.callId !== callId) return;
      if (delivered === 0) { this.finish("offline", false); return; }
      this.ringTimer = setTimeout(() => { if (this.state.phase === "calling") this.endCall("no-answer"); }, RING_TIMEOUT_MS);
    } catch (error) {
      if (this.state.callId !== callId) return;
      if ((error as Error)?.message?.startsWith("signal")) this.finish("signalling-failed", false);
      else this.failToStart(error);
    }
  }

  async accept(): Promise<void> {
    if (this.state.phase !== "ringing" || !this.pendingOffer || !this.state.callId) return;
    const callId = this.state.callId;
    this.set({ phase: "connecting" });
    try {
      const stream = await this.openMedia(this.state.media);
      if (this.state.callId !== callId) { stream.getTracks().forEach((t) => t.stop()); return; }
      this.set({ localStream: stream });
      void this.detectCameraSwitch(this.state.media);
      const pc = this.buildPeer(stream);
      await pc.setRemoteDescription({ type: "offer", sdp: this.pendingOffer });
      this.pendingOffer = null;
      await this.flushCandidates(pc);
      const answer = await pc.createAnswer();
      await pc.setLocalDescription(answer);
      await this.send({ type: "answer", callId, sdp: answer.sdp });
    } catch (error) {
      if (this.state.callId !== callId) return;
      // Tell the caller we could not take the call (no mic/camera permission, etc.).
      this.sendQuiet({ type: "reject", callId });
      if ((error as Error)?.message?.startsWith("signal")) this.finish("signalling-failed", false);
      else this.failToStart(error);
    }
  }

  reject(): void {
    if (this.state.phase !== "ringing" || !this.state.callId) return;
    this.sendQuiet({ type: "reject", callId: this.state.callId });
    this.finish(null, false);
  }

  /** Hang up (or cancel) the current call and tell the other side. */
  endCall(reason: CallErrorCode | null = null): void {
    if (this.state.phase === "idle" || this.state.phase === "ended") return;
    if (this.state.callId) this.sendQuiet({ type: "hangup", callId: this.state.callId });
    this.finish(reason, false);
  }

  toggleMute(): void {
    const next = !this.state.muted;
    this.state.localStream?.getAudioTracks().forEach((t) => { t.enabled = !next; });
    this.set({ muted: next });
  }
  toggleCamera(): void {
    if (this.state.media !== "video") return;
    const next = !this.state.cameraOff;
    this.state.localStream?.getVideoTracks().forEach((t) => { t.enabled = !next; });
    this.set({ cameraOff: next });
  }
  async switchCamera(): Promise<void> {
    const stream = this.state.localStream; const pc = this.pc;
    if (!stream || !pc || this.state.media !== "video") return;
    const nextFacing = this.facing === "user" ? "environment" : "user";
    let fresh: MediaStream | null = null;
    try {
      // Device IDs are the most reliable selector in Android WebView. Labels
      // are not always exposed, so also try every non-active camera ID before
      // falling back to facingMode constraints.
      let devices: MediaDeviceInfo[] = [];
      try {
        devices = (await navigator.mediaDevices.enumerateDevices())
          .filter((device) => device.kind === "videoinput" && !!device.deviceId);
      } catch { /* facingMode fallback below */ }

      const activeTrack = stream.getVideoTracks()[0];
      const activeDeviceId = activeTrack?.getSettings?.().deviceId;
      const labelMatch = devices.find((device) => device.deviceId !== activeDeviceId && (
        nextFacing === "environment"
          ? /back|rear|environment|world/i.test(device.label)
          : /front|user|facetime/i.test(device.label)
      ));
      const alternatives = [
        ...(labelMatch ? [labelMatch] : []),
        ...devices.filter((device) => device.deviceId !== activeDeviceId && device.deviceId !== labelMatch?.deviceId)
      ];

      const tryCamera = async (constraints: MediaTrackConstraints): Promise<MediaStream | null> => {
        try {
          const candidate = await navigator.mediaDevices.getUserMedia({ video: constraints, audio: false });
          if (candidate.getVideoTracks().length) return candidate;
          candidate.getTracks().forEach((track) => track.stop());
        } catch { /* try the next camera selector */ }
        return null;
      };

      for (const device of alternatives) {
        fresh = await tryCamera({ deviceId: { exact: device.deviceId } });
        if (fresh) break;
      }
      if (!fresh) fresh = await tryCamera({ facingMode: { exact: nextFacing } });
      if (!fresh) fresh = await tryCamera({ facingMode: { ideal: nextFacing } });

      const track = fresh?.getVideoTracks()[0];
      const sender = pc.getSenders().find((candidate) => candidate.track?.kind === "video");
      if (!track || !sender) { fresh?.getTracks().forEach((candidate) => candidate.stop()); return; }
      track.enabled = !this.state.cameraOff;
      await sender.replaceTrack(track);
      stream.getVideoTracks().forEach((oldTrack) => { stream.removeTrack(oldTrack); oldTrack.stop(); });
      stream.addTrack(track);
      this.facing = nextFacing;
      this.set({ localStream: stream, canSwitchCamera: true });
    } catch {
      fresh?.getTracks().forEach((track) => track.stop());
      // Keep the current camera alive if the requested camera is unavailable.
    }
  }

  // ── signalling in ──────────────────────────────────────────────────────────
  private async flushCandidates(pc: RTCPeerConnection) {
    const queued = this.pendingCandidates; this.pendingCandidates = [];
    for (const c of queued) { try { await pc.addIceCandidate(c); } catch { /* stale candidate */ } }
  }

  /** Handle one frame from the user's inbox. Exposed for tests. */
  async onSignal(message: InboundSignal): Promise<void> {
    if (message?.kind !== "call-signal" || !message.signal || typeof message.senderId !== "string") return;
    const { signal, senderId, conversationId } = message;
    const active = this.state.phase !== "idle" && this.state.phase !== "ended";

    if (signal.type === "offer") {
      if (!signal.sdp || (signal.media !== "audio" && signal.media !== "video")) return;
      // Renegotiation (ICE restart) for the call already in progress with this peer.
      if (active && signal.callId === this.state.callId && senderId === this.state.peerId && this.pc) {
        try {
          await this.pc.setRemoteDescription({ type: "offer", sdp: signal.sdp });
          const answer = await this.pc.createAnswer();
          await this.pc.setLocalDescription(answer);
          await this.send({ type: "answer", callId: signal.callId, sdp: answer.sdp });
        } catch { /* the caller's grace timer handles failure */ }
        return;
      }
      if (active) {
        // Already in another call: tell this caller we are busy (once per call id).
        if (!this.busyReplied.has(signal.callId)) {
          this.busyReplied.add(signal.callId);
          if (this.busyReplied.size > 50) this.busyReplied.clear();
          this.sendQuiet({ type: "busy", callId: signal.callId }, conversationId, senderId);
        }
        return;
      }
      clearTimeout(this.endedReset);
      this.pendingCandidates = []; this.pendingOffer = signal.sdp;
      this.state = { ...idle(), phase: "ringing", callId: signal.callId, conversationId, peerId: senderId, peerName: message.senderName ?? "", media: signal.media, direction: "incoming" };
      this.set({});
      // An unanswered incoming call stops ringing on its own.
      this.ringTimer = setTimeout(() => { if (this.state.phase === "ringing") this.finish("no-answer", false); }, RING_TIMEOUT_MS + 5000);
      return;
    }

    // Everything else must belong to the current call and come from its peer.
    if (!active || signal.callId !== this.state.callId || senderId !== this.state.peerId) return;

    if (signal.type === "answer" && this.pc && signal.sdp) {
      try {
        await this.pc.setRemoteDescription({ type: "answer", sdp: signal.sdp });
        clearTimeout(this.ringTimer);
        if (this.state.phase === "calling") this.set({ phase: "connecting" });
        await this.flushCandidates(this.pc);
      } catch { this.endCall("connection-failed"); }
    } else if (signal.type === "ice-candidate" && signal.candidate) {
      if (this.pc?.remoteDescription) { try { await this.pc.addIceCandidate(signal.candidate); } catch { /* stale */ } }
      else if (this.pendingCandidates.length < 200) this.pendingCandidates.push(signal.candidate);
    } else if (signal.type === "reject") {
      this.finish(this.state.direction === "outgoing" ? "rejected" : null, false);
    } else if (signal.type === "busy") {
      this.finish("busy", false);
    } else if (signal.type === "hangup") {
      // A hang-up before the call was answered is "missed", afterwards a normal end.
      this.finish(this.state.phase === "ringing" ? "peer-left" : null, false);
    }
  }

  // ── teardown ───────────────────────────────────────────────────────────────
  private finish(error: CallErrorCode | null, _notify: boolean) {
    clearTimeout(this.ringTimer); clearTimeout(this.reconnectTimer);
    const { localStream } = this.state;
    localStream?.getTracks().forEach((t) => t.stop());
    this.state.remoteStream?.getTracks().forEach((t) => t.stop());
    if (this.pc) {
      this.pc.ontrack = null; this.pc.onicecandidate = null; this.pc.onconnectionstatechange = null;
      try { this.pc.close(); } catch { /* ignore */ }
      this.pc = null;
    }
    this.pendingOffer = null; this.pendingCandidates = [];
    this.facing = "user";
    this.state = { ...this.state, phase: "ended", error, localStream: null, remoteStream: null, connectedAt: this.state.connectedAt };
    this.listeners.forEach((l) => l(this.state));
    // Keep actionable error details visible until the user dismisses them.
    // Normal hang-ups still clear automatically after a short pause.
    clearTimeout(this.endedReset);
    this.endedReset = undefined;
    if (!error) {
      this.endedReset = setTimeout(() => { if (this.state.phase === "ended") this.set({ ...idle() }); }, 1500);
    }
  }

  dismissEnded(): void { if (this.state.phase === "ended") { clearTimeout(this.endedReset); this.set({ ...idle() }); } }
  /** Sign-out / unmount: drop everything without signalling. */
  destroy(): void { this.stopInbox(); if (this.state.phase !== "idle") this.endCall(); clearTimeout(this.endedReset); }
}
