import React, { useEffect, useRef, useState } from "react";

type PuterMessage = { role: "user" | "assistant"; content: string };
type PuterApi = { ai: { chat(messages: PuterMessage[], options: { model: string; stream: true }): Promise<AsyncIterable<{ text?: string }>> } };
declare global { interface Window { puter?: PuterApi } }

const SCRIPT_URL = "https://js.puter.com/v2/";
const HISTORY_KEY = "hangowler_ai_history_v1";
const MODELS = [
  { id: "cloudflare-workers-ai", label: "Owler Ai · Cloudflare" },
];

type Props = { onClose: () => void };

export function AIAssistant({ onClose }: Props) {
  const [messages, setMessages] = useState<AiMessage[]>(() => {
    try { const value = JSON.parse(localStorage.getItem(HISTORY_KEY) || "[]"); return Array.isArray(value) ? value.slice(-80) : []; }
    catch { return []; }
  });
  const [draft, setDraft] = useState("");
  const [model, setModel] = useState(MODELS[0].id);
  const [loading, setLoading] = useState(false);
  const [ready] = useState(true);
  const [error, setError] = useState("");
  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);


  useEffect(() => { localStorage.setItem(HISTORY_KEY, JSON.stringify(messages.slice(-80))); scrollRef.current?.scrollTo({ top: scrollRef.current.scrollHeight, behavior: "smooth" }); }, [messages]);

  async function sendMessage() {
    const text = draft.trim();
    if (!text || loading) return;
    const next: AiMessage[] = [...messages, { role: "user", content: text }].slice(-12);
    setMessages([...next, { role: "assistant", content: "" }]);
    setDraft(""); setLoading(true); setError("");
    try {
      const apiBase = (((import.meta as ImportMeta & { env?: { VITE_API_BASE_URL?: string } }).env?.VITE_API_BASE_URL) ?? "").replace(/\\/+$/, "");
      const response = await fetch(apiBase + "/api/ai/chat", {
        method: "POST",
        credentials: "include",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ model, messages: next })
      });
      const payload = await response.json().catch(() => ({})) as { answer?: string; error?: string };
      if (!response.ok || typeof payload.answer !== "string" || !payload.answer.trim()) {
        throw new Error(payload.error || "Owler Ai could not complete that request.");
      }
      setMessages([...next, { role: "assistant", content: payload.answer }]);
    } catch (cause) {
      setMessages(next);
      setError(cause instanceof Error ? cause.message : "Owler Ai is temporarily unavailable.");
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
        <span className={ready ? "ho-ai-status ready" : "ho-ai-status"}>{ready ? "Cloudflare AI" : "Connecting…"}</span>
      </div>
      <div className="ho-ai-messages" ref={scrollRef}>
        {messages.length === 0 ? <div className="ho-ai-welcome"><div className="ho-ai-welcome-mark">🦉</div><h2>What can I help with?</h2><p>Ask questions, explore ideas, write, learn or work through code.</p><div className="ho-ai-prompts"><button onClick={() => setDraft("Help me plan a new project")}>Plan a project</button><button onClick={() => setDraft("Explain this topic in simple terms: ")}>Explain a topic</button><button onClick={() => setDraft("Help me debug this code: ")}>Debug code</button></div></div> : messages.map((message, index) => <article className={message.role === "user" ? "ho-ai-message user" : "ho-ai-message assistant"} key={index}><span className="ho-ai-avatar">{message.role === "user" ? "You" : "🦉"}</span><div className="ho-ai-bubble">{message.content || (loading && index === messages.length - 1 ? <span className="ho-ai-typing">Thinking…</span> : "")}</div></article>)}
      </div>
      {error && <div className="ho-ai-error" role="alert">{error}</div>}
      <form className="ho-ai-composer" onSubmit={event => { event.preventDefault(); void sendMessage(); }}>
        <textarea ref={inputRef} value={draft} onChange={event => setDraft(event.target.value)} onKeyDown={event => { if (event.key === "Enter" && !event.shiftKey) { event.preventDefault(); void sendMessage(); } }} placeholder="Message Owler Ai…" rows={2} disabled={loading} />
        <button type="submit" disabled={!draft.trim() || loading || !ready} aria-label="Send message">{loading ? "…" : "↑"}</button>
      </form>
      <p className="ho-ai-disclaimer">AI responses may be inaccurate. Requests you send are processed by HangOwler through Cloudflare Workers AI.</p>
    </section>
  );
}
