import React, { useEffect, useRef, useState } from "react";
import type { CallController, CallState } from "../calls";
import { callText, type CallTextKey } from "../callText";

function useStream(ref: React.RefObject<HTMLVideoElement>, stream: MediaStream | null) {
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (el.srcObject !== stream) el.srcObject = stream;
    if (stream) void el.play().catch(() => undefined);
  }, [ref, stream]);
}

function formatDuration(totalSeconds: number): string {
  const m = Math.floor(totalSeconds / 60); const s = totalSeconds % 60;
  return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
}

/** Full-screen call UI: incoming-call prompt, outgoing/connecting status, in-call controls and the ended card. */
export function CallOverlay({ controller, state, language }: { controller: CallController; state: CallState; language: string }) {
  const t = callText(language);
  const remoteRef = useRef<HTMLVideoElement>(null);
  const localRef = useRef<HTMLVideoElement>(null);
  const [now, setNow] = useState(() => Date.now());
  useStream(remoteRef, state.remoteStream);
  useStream(localRef, state.localStream);
  useEffect(() => {
    if (state.phase !== "connected" && state.phase !== "reconnecting") return;
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [state.phase]);
  if (state.phase === "idle") return null;

  const seconds = state.connectedAt ? Math.max(0, Math.floor(((state.phase === "ended" ? Date.now() : now) - state.connectedAt) / 1000)) : 0;
  const video = state.media === "video";
  const statusKey: Partial<Record<CallState["phase"], CallTextKey>> = { calling: "calling", connecting: "connecting", reconnecting: "reconnecting", ended: "callEnded" };
  const status = state.phase === "ringing"
    ? t[video ? "incomingVideo" : "incomingVoice"]
    : state.phase === "connected" ? formatDuration(seconds)
    : t[statusKey[state.phase] ?? "connecting"];
  const errorText = state.error ? t[`err_${state.error}` as CallTextKey] : "";
  const initial = (state.peerName || "?").trim().charAt(0).toUpperCase();
  const live = state.phase === "connected" || state.phase === "reconnecting" || state.phase === "connecting" || state.phase === "calling";
  const remoteHasVideo = !!state.remoteStream?.getVideoTracks().length;

  return (
    <div className={`call-overlay call-${state.phase}${video && remoteHasVideo && state.phase === "connected" ? " call-video-active" : ""}`} role="dialog" aria-modal="true" aria-label={state.peerName || t.voiceCall} data-call-phase={state.phase}>
      {/* Always mounted: it is also what plays the remote audio on voice calls. */}
      <video ref={remoteRef} className={`call-remote-video${video && remoteHasVideo && state.phase === "connected" ? " visible" : ""}`} autoPlay playsInline aria-label={t.remoteVideo} />
      <div className="call-center">
        <div className="call-avatar" aria-hidden="true">{initial}</div>
        <h2 className="call-peer">{state.peerName}</h2>
        <p className="call-status" role="status" aria-live="polite" data-testid="call-status">{status}</p>
        {state.phase === "ended" && errorText && <p className="call-error" role="alert">{errorText}</p>}
      </div>
      {video && live && <video ref={localRef} className={`call-local-video${state.cameraOff ? " off" : ""}`} autoPlay playsInline muted aria-label={t.localVideo} />}
      {video && state.cameraOff && live && <span className="call-camera-off-note">{t.remoteCameraOff}</span>}
      <div className="call-controls">
        {state.phase === "ringing" && <>
          <button type="button" className="call-btn decline" onClick={() => controller.reject()}><span aria-hidden="true">✕</span><small>{t.decline}</small></button>
          <button type="button" className="call-btn accept" onClick={() => void controller.accept()}><span aria-hidden="true">{video ? "▶" : "✆"}</span><small>{t.accept}</small></button>
        </>}
        {live && <>
          <button type="button" className={`call-btn${state.muted ? " active" : ""}`} aria-pressed={state.muted} onClick={() => controller.toggleMute()}><span aria-hidden="true">{state.muted ? "🔇" : "🎙"}</span><small>{state.muted ? t.unmute : t.mute}</small></button>
          {video && <button type="button" className={`call-btn${state.cameraOff ? " active" : ""}`} aria-pressed={state.cameraOff} onClick={() => controller.toggleCamera()}><span aria-hidden="true">{state.cameraOff ? "🚫" : "📷"}</span><small>{state.cameraOff ? t.cameraOn : t.cameraOff}</small></button>}
          {video && <button type="button" className="call-btn" onClick={() => void controller.switchCamera()} aria-label={t.switchCamera}><span aria-hidden="true">⟲</span><small>{t.switchCamera}</small></button>}
          <button type="button" className="call-btn decline" onClick={() => controller.endCall()}><span aria-hidden="true">✕</span><small>{t.hangUp}</small></button>
        </>}
        {state.phase === "ended" && <button type="button" className="call-btn" onClick={() => controller.dismissEnded()}><span aria-hidden="true">✓</span><small>{t.dismiss}</small></button>}
      </div>
    </div>
  );
}
