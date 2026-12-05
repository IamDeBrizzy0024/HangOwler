import React from "react";
import ReactDOM from "react-dom/client";
import { HangOwlerApp } from "./components/HangOwlerApp";
import "./styles/hangowler.css";

if ("serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("/sw.js").catch(() => {
      // The app remains usable when service workers are unavailable.
    });
  });
}

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <HangOwlerApp />
  </React.StrictMode>
);
