import React, { useEffect, useRef, useState } from "react";

type PuterMessage = { role: "user" | "assistant"; content: string };
type PuterApi = { ai: { chat(messages: PuterMessage[], options: { model: string; stream: true }): Promise<AsyncIterable<{ text?: string }>> } };
declare global { interface Window { puter?: PuterApi } }

const SCRIPT_URL = "https://js.puter.com/v2/";
const HISTORY_KEY = "hangowler_ai_history_v1";
const MODELS = [
  { id: "claude-sonnet-4", label: "Claude Sonnet 4" },
  { id: "claude-opus-4", label: "Claude Opus 4" },
  { id: "claude-3-7-sonnet", label: "Claude 3.7 Sonnet" },
];

type Props = { onClose: () => void };

export function AIAssistant({ onClose }: Props) {
  const [messages, setMessages] = useState<PuterMessage[]>(() => {
    try { const value = JSON.parse(localStorage.getItem(HISTORY_KEY) || "[]"); return Array.isArray(value) ? value.slice(-80) : []; }
    catch { return []; }
  });
  const [draft, setDraft] = useState("");
  const [model, setModel] = useState(MODELS[0].id);
  const [loading, setLoading] = useState(false);
  const [ready, setReady] = useState(typeof window !== "undefined" && !!window.puter);
  const [error, setError] = useState("");
  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    if (window.puter) { setReady(true); return; }
    const existing = document.querySelector<HTMLScriptElement>('script[data-hangowler-puter="true"]');
    const script = existing ?? document.createElement("script");
    const onLoad = () => setReady(!!window.puter);
    const onError = () => setError("AI service could not load. Check your connection and try again.");
    script.addEventListener("load", onLoad);
    script.addEventListener("error", onError);
    if (!existing) { script.src = SCRIPT_URL; script.async = true; script.dataset.hangowlerPuter = "true"; document.head.appendChild(script); }
    return () => { script.removeEventListener("load", onLoad); script.removeEventListener("error", onError); };
  }, []);

  useEffect(() => { localStorage.setItem(HISTORY_KEY, JSON.stringify(messages.slice(-80))); scrollRef.current?.scrollTo({ top: scrollRef.current.scrollHeight, behavior: "smooth" }); }, [messages]);

  async function sendMessage() {
    const text = draft.trim();
    if (!text || loading) return;
    if (!window.puter) { setError("AI service is still loading. Please try again."); return; }
    const next: PuterMessage[] = [...messages, { role: "user", content: text }];
    setMessages([...next, { role: "assistant", content: "" }]);
    setDraft(""); setLoading(true); setError("");
    try {
      const response = await window.puter.ai.chat(next, { model, stream: true });
      let answer = "";
      for await (const part of response) {
        if (part?.text) {
          answer += part.text;
          setMessages([...next, { role: "assistant", content: answer }]);
        }
      }
      if (!answer.trim()) throw new Error("The AI returned an empty response. Please try again.");
    } catch (cause) {
      setMessages(next);
      const message = cause instanceof Error ? cause.message : "The AI request failed.";
      setError(message.includes("auth") || message.includes("sign") ? "Puter may ask you to sign in or authorize AI access. Complete its prompt, then send again." : message);
    } finally { setLoading(false); inputRef.current?.focus(); }
  }

  function newChat() { if (loading) return; setMessages([]); setError(""); }
  return (
    <section className="ho-ai-screen" aria-label="Owler Ai">
      <header className="ho-ai-header">
        <button type="button" className="ho-ai-back" onClick={onClose} aria-label="Back to HangOwler">‹</button>
        <div className="ho-ai-brand"><span className="ho-ai-mark" aria-label="HangOwler owl logo">🦉</span><div><strong>Owler Ai</strong><small>Your AI assistant</small></div></div>
        <button type="button" className="ho-ai-new" onClick={newChat} disabled={loading}>New chat</button>
      </header>
      <div className="ho-ai-model-row">
        <label htmlFor="ho-ai-model">Model</label>
        <select id="ho-ai-model" value={model} onChange={event => setModel(event.target.value)} disabled={loading}>
          {MODELS.map(item => <option key={item.id} value={item.id}>{item.label}</option>)}
        </select>
        <span className={ready ? "ho-ai-status ready" : "ho-ai-status"}>{ready ? "Service ready" : "Connecting…"}</span>
      </div>
      <div className="ho-ai-messages" ref={scrollRef}>
        {messages.length === 0 ? <div className="ho-ai-welcome"><div className="ho-ai-welcome-mark">🦉</div><h2>What can I help with?</h2><p>Ask questions, explore ideas, write, learn or work through code.</p><div className="ho-ai-prompts"><button onClick={() => setDraft("Help me plan a new project")}>Plan a project</button><button onClick={() => setDraft("Explain this topic in simple terms: ")}>Explain a topic</button><button onClick={() => setDraft("Help me debug this code: ")}>Debug code</button></div></div> : messages.map((message, index) => <article className={message.role === "user" ? "ho-ai-message user" : "ho-ai-message assistant"} key={index}><span className="ho-ai-avatar">{message.role === "user" ? "You" : "🦉"}</span><div className="ho-ai-bubble">{message.content || (loading && index === messages.length - 1 ? <span className="ho-ai-typing">Thinking…</span> : "")}</div></article>)}
      </div>
      {error && <div className="ho-ai-error" role="alert">{error}</div>}
      <form className="ho-ai-composer" onSubmit={event => { event.preventDefault(); void sendMessage(); }}>
        <textarea ref={inputRef} value={draft} onChange={event => setDraft(event.target.value)} onKeyDown={event => { if (event.key === "Enter" && !event.shiftKey) { event.preventDefault(); void sendMessage(); } }} placeholder="Message Owler Ai…" rows={2} disabled={loading} />
        <button type="submit" disabled={!draft.trim() || loading || !ready} aria-label="Send message">{loading ? "…" : "↑"}</button>
      </form>
      <p className="ho-ai-disclaimer">AI responses may be inaccurate. AI usage is provided through Puter and may have its own limits or sign-in requirements.</p>
    </section>
  );
}
