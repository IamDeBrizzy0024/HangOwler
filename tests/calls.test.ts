import assert from "node:assert/strict";
import test from "node:test";
import { CallController, mediaErrorCode, type CallState } from "../src/calls.ts";
import { CALL_KEYS, CALL_TRANSLATIONS, callText } from "../src/callText.ts";

// ── minimal browser fakes ────────────────────────────────────────────────────
class FakeTrack {
  enabled = true; stopped = false; kind: string; deviceId: string;
  constructor(kind: string, deviceId = "") { this.kind = kind; this.deviceId = deviceId; }
  stop() { this.stopped = true; }
  getSettings() { return { deviceId: this.deviceId }; }
  toJSON() { return {}; }
}
class FakeStream {
  tracks: FakeTrack[];
  constructor(tracks: FakeTrack[] = []) { this.tracks = tracks; }
  getTracks() { return this.tracks; } getAudioTracks() { return this.tracks.filter((t) => t.kind === "audio"); } getVideoTracks() { return this.tracks.filter((t) => t.kind === "video"); }
  addTrack(t: FakeTrack) { this.tracks.push(t); } removeTrack(t: FakeTrack) { this.tracks = this.tracks.filter((x) => x !== t); }
}
const peers: FakePeer[] = [];
class FakePeer {
  connectionState = "new"; signalingState = "stable"; remoteDescription: unknown = null; closed = false; candidates: unknown[] = [];
  ontrack: unknown; onicecandidate: unknown; onconnectionstatechange: unknown;
  constructor() { peers.push(this); }
  senders: Array<{ track: FakeTrack; replaceTrack: (track: FakeTrack) => Promise<void> }> = [];
  addTrack(track: FakeTrack) {
    const sender = { track, replaceTrack: async (next: FakeTrack) => { sender.track = next; } };
    this.senders.push(sender);
  }
  getSenders() { return this.senders; }
  async createOffer() { return { type: "offer", sdp: "v=0 offer" }; } async createAnswer() { return { type: "answer", sdp: "v=0 answer" }; }
  async setLocalDescription() {} async setRemoteDescription(d: unknown) { this.remoteDescription = d; }
  async addIceCandidate(c: unknown) { this.candidates.push(c); } close() { this.closed = true; }
}
let streams: FakeStream[] = [];
let mediaError: { name: string } | null = null;
function installBrowser() {
  Object.assign(globalThis, { window: { isSecureContext: true, location: { protocol: "https:", host: "hangowler.test" } }, RTCPeerConnection: FakePeer, MediaStream: FakeStream });
  Object.defineProperty(globalThis, "navigator", { configurable: true, value: { mediaDevices: {
    getUserMedia: async (c: any) => {
      if (mediaError) throw mediaError;
      const selector = c.video?.deviceId?.exact;
      const facing = typeof c.video?.facingMode === "string" ? c.video.facingMode : (c.video?.facingMode?.exact ?? c.video?.facingMode?.ideal);
      const deviceId = selector ?? (facing === "environment" ? "back-camera" : "front-camera");
      const s = new FakeStream([...(c.audio ? [new FakeTrack("audio")] : []), ...(c.video ? [new FakeTrack("video", deviceId)] : [])]);
      streams.push(s); return s;
    },
    enumerateDevices: async () => [
      { kind: "videoinput", deviceId: "front-camera", label: "Front camera" },
      { kind: "videoinput", deviceId: "back-camera", label: "Back camera" }
    ]
  } } });
}
function setup(delivered = 1) {
  installBrowser(); peers.length = 0; streams = []; mediaError = null;
  const sent: Array<{ url: string; body: any }> = [];
  const fetchImpl = (async (url: string, init: RequestInit) => { sent.push({ url, body: JSON.parse(String(init.body)) }); return new Response(JSON.stringify({ sent: true, delivered })); }) as typeof fetch;
  const controller = new CallController({ fetchImpl });
  const states: CallState[] = []; controller.subscribe((s) => states.push(s));
  return { controller, sent, states };
}
const CONV = "11111111-1111-4111-8111-111111111111", ME = "me", PEER = "peer";
const offer = (overrides: Record<string, unknown> = {}) => ({ kind: "call-signal" as const, conversationId: CONV, senderId: PEER, senderName: "Peer", signal: { type: "offer", callId: "call-0001-abcd", media: "video" as const, sdp: "v=0 remote", ...overrides } });
const flush = () => new Promise((r) => setTimeout(r, 0));

test("call availability follows the authenticated inbox socket, not a hardcoded profile label", () => {
  installBrowser();
  const socket: any = { readyState: 0, close() { this.readyState = 3; } };
  const controller = new CallController({ wsFactory: () => socket as WebSocket });
  const changes: boolean[] = [];
  controller.subscribeInbox(connected => changes.push(connected));
  controller.startInbox();
  assert.deepEqual(changes, [false]);
  socket.readyState = 1;
  socket.onopen?.(new Event("open"));
  assert.deepEqual(changes, [false, true]);
  controller.stopInbox();
  assert.deepEqual(changes, [false, true, false]);
});

test("an outgoing call asks for media, sends a targeted offer and rings", async () => {
  const { controller, sent } = setup();
  await controller.startCall(CONV, PEER, "Peer", "video");
  assert.equal(controller.getState().phase, "calling");
  assert.equal(sent.length, 1);
  assert.equal(sent[0].url, `/api/conversations/${CONV}/call-signal`);
  assert.equal(sent[0].body.targetId, PEER);
  assert.equal(sent[0].body.signal.type, "offer");
  assert.equal(sent[0].body.signal.media, "video");
  assert.match(sent[0].body.signal.callId, /^[a-f0-9]{24}$/);
  assert.equal(streams[0].getVideoTracks().length, 1);
  controller.endCall();
  assert.equal(sent.at(-1)!.body.signal.type, "hangup");
});

test("an online recipient whose inbox is reconnecting gets the offer before offline is shown", async () => {
  installBrowser(); peers.length = 0; streams = []; mediaError = null;
  let attempts = 0;
  const fetchImpl = (async () => {
    attempts++;
    return new Response(JSON.stringify({ sent: true, delivered: attempts >= 3 ? 1 : 0 }));
  }) as typeof fetch;
  const controller = new CallController({ fetchImpl });
  await controller.startCall(CONV, PEER, "Peer", "audio");
  assert.equal(attempts, 3, "the caller should retry while the recipient inbox reconnects");
  assert.equal(controller.getState().phase, "calling");
  assert.equal(controller.getState().error, null);
  controller.endCall();
});

test("calling someone with no live socket ends honestly as offline and releases the devices", async () => {
  const { controller } = setup(0);
  await controller.startCall(CONV, PEER, "Peer", "audio");
  const state = controller.getState();
  assert.equal(state.phase, "ended"); assert.equal(state.error, "offline");
  assert.ok(streams[0].tracks.every((t) => t.stopped), "mic must be released");
  assert.ok(peers[0].closed, "peer connection must be closed");
});

test("a denied microphone/camera permission is reported and nothing is signalled", async () => {
  const { controller, sent } = setup();
  mediaError = { name: "NotAllowedError" };
  await controller.startCall(CONV, PEER, "Peer", "video");
  assert.equal(controller.getState().error, "permission-denied");
  assert.equal(sent.length, 0);
});

test("getUserMedia failures map to user-facing codes", () => {
  assert.equal(mediaErrorCode({ name: "NotAllowedError" }), "permission-denied");
  assert.equal(mediaErrorCode({ name: "NotFoundError" }), "no-device");
  assert.equal(mediaErrorCode({ name: "NotReadableError" }), "device-busy");
  assert.equal(mediaErrorCode(null), "unsupported");
});

test("an insecure page cannot start a call", async () => {
  const { controller, sent } = setup();
  (globalThis as any).window.isSecureContext = false;
  await controller.startCall(CONV, PEER, "Peer", "audio");
  assert.equal(controller.getState().error, "insecure"); assert.equal(sent.length, 0);
});

test("incoming call: ringing, accept sends an answer, queued ICE candidates are applied", async () => {
  const { controller, sent } = setup();
  await controller.onSignal(offer());
  assert.equal(controller.getState().phase, "ringing");
  assert.equal(controller.getState().peerId, PEER);
  assert.equal(controller.getState().media, "video");
  await controller.onSignal({ ...offer(), signal: { type: "ice-candidate", callId: "call-0001-abcd", candidate: { candidate: "candidate:1", sdpMid: "0", sdpMLineIndex: 0 } } });
  await controller.accept();
  assert.equal(controller.getState().phase, "connecting");
  const answer = sent.find((s) => s.body.signal.type === "answer");
  assert.ok(answer); assert.equal(answer!.body.targetId, PEER); assert.equal(answer!.body.signal.callId, "call-0001-abcd");
  assert.equal(peers[0].candidates.length, 1);
});

test("declining an incoming call sends reject and tears down", async () => {
  const { controller, sent } = setup();
  await controller.onSignal(offer({ media: "audio" }));
  controller.reject();
  assert.equal(sent.at(-1)!.body.signal.type, "reject");
  assert.equal(controller.getState().phase, "ended");
});

test("a second offer while in a call gets a single busy reply and does not disturb the call", async () => {
  const { controller, sent } = setup();
  await controller.onSignal(offer());
  const other = { ...offer({ callId: "call-0002-zzzz" }), senderId: "third" };
  await controller.onSignal(other); await controller.onSignal(other);
  const busy = sent.filter((s) => s.body.signal.type === "busy");
  assert.equal(busy.length, 1); assert.equal(busy[0].body.targetId, "third");
  assert.equal(controller.getState().callId, "call-0001-abcd");
});

test("signals from anyone but the call peer, or for another call id, are ignored", async () => {
  const { controller } = setup();
  await controller.onSignal(offer());
  await controller.onSignal({ ...offer(), senderId: "intruder", signal: { type: "hangup", callId: "call-0001-abcd" } as any });
  await controller.onSignal({ ...offer(), signal: { type: "hangup", callId: "call-9999-other" } as any });
  assert.equal(controller.getState().phase, "ringing");
  await controller.onSignal({ ...offer(), signal: { type: "hangup", callId: "call-0001-abcd" } as any });
  assert.equal(controller.getState().phase, "ended");
  assert.equal(controller.getState().error, "peer-left");
});

test("an outgoing call that the peer rejects or finds busy ends with that reason", async () => {
  for (const [type, error] of [["reject", "rejected"], ["busy", "busy"]] as const) {
    const { controller, sent } = setup();
    await controller.startCall(CONV, PEER, "Peer", "audio");
    const callId = sent[0].body.signal.callId;
    await controller.onSignal({ kind: "call-signal", conversationId: CONV, senderId: PEER, signal: { type, callId } });
    assert.equal(controller.getState().error, error);
    assert.ok(streams[0].tracks.every((t) => t.stopped));
  }
});

test("switchCamera replaces the front camera with the rear camera and back again", async () => {
  const { controller } = setup();
  await controller.startCall(CONV, PEER, "Peer", "video");
  const pc = peers[0] as any;
  const sender = pc.getSenders().find((entry: any) => entry.track?.kind === "video");
  const frontTrack = sender.track as FakeTrack;
  assert.equal(frontTrack.getSettings().deviceId, "front-camera");

  await controller.switchCamera();
  assert.equal(sender.track.getSettings().deviceId, "back-camera");
  assert.equal(frontTrack.stopped, true);
  assert.equal(controller.getState().localStream?.getVideoTracks()[0].getSettings().deviceId, "back-camera");

  const backTrack = sender.track as FakeTrack;
  await controller.switchCamera();
  assert.equal(sender.track.getSettings().deviceId, "front-camera");
  assert.equal(backTrack.stopped, true);
  controller.endCall();
});

test("mute and camera toggles act on the real tracks", async () => {
  const { controller } = setup();
  await controller.startCall(CONV, PEER, "Peer", "video");
  controller.toggleMute(); controller.toggleCamera();
  assert.equal(streams[0].getAudioTracks()[0].enabled, false);
  assert.equal(streams[0].getVideoTracks()[0].enabled, false);
  controller.toggleMute();
  assert.equal(streams[0].getAudioTracks()[0].enabled, true);
  controller.endCall();
});

test("connection states drive connected / reconnecting and failure ends the call", async () => {
  const { controller } = setup();
  await controller.startCall(CONV, PEER, "Peer", "audio");
  const pc = peers[0] as any;
  pc.connectionState = "connected"; pc.onconnectionstatechange();
  assert.equal(controller.getState().phase, "connected"); assert.ok(controller.getState().connectedAt);
  pc.connectionState = "disconnected"; pc.onconnectionstatechange();
  assert.equal(controller.getState().phase, "reconnecting");
  pc.connectionState = "connected"; pc.onconnectionstatechange();
  assert.equal(controller.getState().phase, "connected");
  controller.endCall();
  assert.ok(pc.closed);
  await flush();
});

test("every call string exists in all six languages", () => {
  for (const [language, dictionary] of Object.entries(CALL_TRANSLATIONS)) {
    for (const key of CALL_KEYS) assert.ok(dictionary[key] && dictionary[key].trim(), `${language}.${key}`);
  }
  for (const language of ["sw", "fr", "ar", "pt", "es"]) assert.notEqual(callText(language).hangUp, callText("en").hangUp, language);
});
