import React from "react";
import ReactDOM from "react-dom/client";
import { HangOwlerApp } from "./components/HangOwlerApp";
import "./styles/hangowler.css";

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <HangOwlerApp />
  </React.StrictMode>
);
