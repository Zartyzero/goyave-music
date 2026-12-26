import { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { invoke } from "@tauri-apps/api/core";
import logo from "./assets/logo.png";
import icon from "./assets/icon.png";
import Lyrics from "./Lyrics";
import Settings from "./Settings";
import { applyTheme, Btn, useNowPlaying } from "./shared";
import "./style.css";
import "./mobile.css";

// The child webviews draw above this page, so none is opened until the splash is done.
function Splash({ onDone }: { onDone: () => void }) {
  return (
    <div className="splash" onClick={onDone}>
      <div>
        <img className="gray" src={logo} alt="" />
        <img className="color" src={logo} alt="Loading Tsukine" onAnimationEnd={onDone} />
      </div>
    </div>
  );
}

// Sends a listen to ListenBrainz once half the song (or 4 minutes) has played.
function useScrobbler() {
  useEffect(() => {
    let key = "", started = 0, sent = false;
    const timer = setInterval(async () => {
      const token = localStorage.getItem("listenbrainz");
      if (!token) return;
      const t = await invoke<{ title: string; artist: string; playing: boolean; position: number; duration: number } | null>("now_playing");
      if (!t?.playing) return;
      if (t.title + t.artist !== key) { key = t.title + t.artist; started = Math.floor(Date.now() / 1000); sent = false; }
      if (sent || t.duration <= 30 || t.position < Math.min(240, t.duration / 2)) return;
      sent = true;
      fetch("https://api.listenbrainz.org/1/submit-listens", {
        method: "POST",
        headers: { Authorization: `Token ${token}`, "Content-Type": "application/json" },
        body: JSON.stringify({ listen_type: "single", payload: [{ listened_at: started, track_metadata: { artist_name: t.artist, track_name: t.title } }] }),
      }).catch(() => {});
    }, 5000);
    return () => clearInterval(timer);
  }, []);
}

function App() {
  useScrobbler();
  const now = useNowPlaying(2000);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState<"music" | "lyrics" | "settings">("music");
  const [service, setService] = useState(() => localStorage.getItem("service") ?? "ytmusic");
  const pick = (id: string) => { localStorage.setItem("service", id); setService(id); setPage("music"); };
  useEffect(() => { invoke("show_player", { visible: !loading && page === "music", provider: service }); }, [loading, page, service]);
  if (loading) return <Splash onDone={() => setLoading(false)} />;
  const nav = (action: string) => invoke("navigate", { action });

  return (
    <div className="app">
      <nav className="titlebar">
        <img src={icon} alt="Tsukine" />
        <Btn icon="back" label="Back" disabled={page !== "music"} onClick={() => nav("back")} />
        <Btn icon="reload" label="Reload" disabled={page !== "music"} onClick={() => nav("reload")} />
        {service === "spotify" && page === "music" && <button onClick={() => nav("library")}>Library</button>}
        <div className="now">{now && <span>{now.art && <img src={now.art} alt="" />}<em><b>{now.title}</b></em></span>}</div>
        <div className="seg">{[["ytmusic", "YT"], ["spotify", "Spotify"]].map(([id, label]) =>
          <button key={id} className={service === id ? "active" : ""} aria-pressed={service === id} onClick={() => pick(id)}>{label}</button>)}
        </div>
      </nav>
      <main>
        {page === "lyrics" && <Lyrics />}
        {page === "settings" && <Settings />}
      </main>
      <nav className="tabbar">
        {(["music", "lyrics", "settings"] as const).map(id =>
          <Btn key={id} icon={id} label={id} className={page === id ? "active" : ""} onClick={() => setPage(id)} />)}
      </nav>
    </div>
  );
}
applyTheme();
createRoot(document.getElementById("root")!).render(<App />);
