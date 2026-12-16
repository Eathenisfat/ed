// Tether relay. The PC pushes screen pictures here and picks up phone commands.
// The phone loads the page at "/", pulls pictures and sends taps, typing and keys.
// Set the shared secret once with:  npx wrangler secret put TETHER_TOKEN

const VIEWER_HTML = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<meta name="theme-color" content="#111111">
<meta name="mobile-web-app-capable" content="yes">
<link rel="manifest" href="/manifest.webmanifest">
<link rel="icon" href="/icon.svg" type="image/svg+xml">
<title>Tether</title>
<style>
  html, body { margin: 0; height: 100%; background: #111; color: #eee; font-family: system-ui, sans-serif; overflow: hidden; }
  #login { position: fixed; inset: 0; display: none; flex-direction: column; align-items: center; justify-content: center; gap: 12px; background: #111; z-index: 5; }
  #login input { font-size: 18px; padding: 10px; width: 260px; max-width: 80vw; border-radius: 8px; border: 1px solid #444; background: #1c1c1c; color: #eee; }
  button { font-size: 15px; padding: 10px 12px; border-radius: 8px; border: 0; background: #2d6cdf; color: #fff; white-space: nowrap; }
  #status { position: fixed; top: 8px; left: 8px; font-size: 13px; background: rgba(0, 0, 0, 0.6); padding: 4px 8px; border-radius: 6px; z-index: 2; }
  #screenWrap { position: fixed; top: 0; left: 0; right: 0; bottom: 60px; display: flex; align-items: center; justify-content: center; overflow: hidden; touch-action: none; }
  #screen { max-width: 100%; max-height: 100%; width: auto; height: auto; user-select: none; -webkit-user-drag: none; }
  #bar { position: fixed; left: 0; right: 0; bottom: 0; height: 60px; display: flex; gap: 6px; align-items: center; background: #1c1c1c; padding: 0 6px; box-sizing: border-box; overflow-x: auto; }
</style>
</head>
<body>
<div id="login">
  <input id="pw" type="password" placeholder="Password" autocomplete="current-password">
  <button id="go">Connect</button>
</div>
<div id="status">Connecting...</div>
<div id="screenWrap"><img id="screen" alt=""></div>
<div id="bar">
  <button data-key="enter">Enter</button>
  <button data-key="backspace">Delete</button>
  <button data-key="tab">Tab</button>
  <button data-key="escape">Esc</button>
  <button data-key="copy">Copy</button>
  <button data-key="paste">Paste</button>
  <button data-key="undo">Undo</button>
  <button data-key="alttab">Alt+Tab</button>
  <button id="typeBtn">Type</button>
  <button id="rightBtn">Right</button>
</div>
<script>
(function () {
  var token = localStorage.getItem("tetherToken") || "";
  var statusEl = document.getElementById("status");
  var screenEl = document.getElementById("screen");
  var wrap = document.getElementById("screenWrap");
  var loginEl = document.getElementById("login");
  var lastUrl = null;
  var rightNext = false;

  function setStatus(text) { statusEl.textContent = text; }
  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }

  function askLogin() {
    loginEl.style.display = "flex";
    document.getElementById("pw").focus();
  }

  document.getElementById("go").onclick = function () {
    token = document.getElementById("pw").value;
    localStorage.setItem("tetherToken", token);
    loginEl.style.display = "none";
    setStatus("Connecting...");
  };

  var frameTag = null;

  async function pollFrames() {
    while (true) {
      try {
        if (!token) { askLogin(); await sleep(500); continue; }
        var headers = { "x-token": token };
        if (frameTag) headers["if-none-match"] = frameTag;
        var res = await fetch("/frame", { headers: headers, cache: "no-store" });
        if (res.status === 401) { localStorage.removeItem("tetherToken"); token = ""; frameTag = null; askLogin(); await sleep(500); continue; }
        if (res.status === 404) { setStatus("PC is off or not connected"); frameTag = null; await sleep(1000); continue; }
        if (res.status === 304) { setStatus("Live"); await sleep(120); continue; }
        if (!res.ok) { setStatus("Relay error " + res.status); await sleep(1500); continue; }
        frameTag = res.headers.get("etag");
        var blob = await res.blob();
        var url = URL.createObjectURL(blob);
        screenEl.src = url;
        if (lastUrl) URL.revokeObjectURL(lastUrl);
        lastUrl = url;
        setStatus("Live");
      } catch (e) {
        setStatus("No connection");
        await sleep(1500);
      }
      // Short wait between checks; a new frame is picked up almost as soon as it lands.
      await sleep(80);
    }
  }

  async function send(cmd) {
    try {
      var res = await fetch("/command", {
        method: "POST",
        headers: { "x-token": token, "content-type": "application/json" },
        body: JSON.stringify(cmd)
      });
      if (res.status === 401) { askLogin(); }
    } catch (e) {
      setStatus("Command failed, check connection");
    }
  }

  // Convert a point on the picture to a fraction of the picture, 0 to 1.
  function fraction(clientX, clientY) {
    var r = screenEl.getBoundingClientRect();
    return {
      x: Math.min(1, Math.max(0, (clientX - r.left) / r.width)),
      y: Math.min(1, Math.max(0, (clientY - r.top) / r.height))
    };
  }

  var start = null;
  var moved = false;
  var pressTimer = null;

  wrap.addEventListener("pointerdown", function (e) {
    start = { x: e.clientX, y: e.clientY };
    moved = false;
    // Holding still for half a second counts as a right click.
    pressTimer = setTimeout(function () {
      if (!moved && start) {
        var p = fraction(start.x, start.y);
        send({ type: "click", x: p.x, y: p.y, button: "right" });
        start = null;
      }
    }, 500);
  });

  wrap.addEventListener("pointermove", function (e) {
    if (!start) return;
    if (Math.abs(e.clientX - start.x) > 12 || Math.abs(e.clientY - start.y) > 12) {
      moved = true;
      clearTimeout(pressTimer);
    }
  });

  wrap.addEventListener("pointerup", function (e) {
    clearTimeout(pressTimer);
    if (!start) return;
    var dx = e.clientX - start.x;
    var dy = e.clientY - start.y;
    if (!moved) {
      var p = fraction(start.x, start.y);
      var button = rightNext ? "right" : "left";
      rightNext = false;
      document.getElementById("rightBtn").style.background = "#2d6cdf";
      send({ type: "click", x: p.x, y: p.y, button: button });
    } else if (Math.abs(dy) > 40 && Math.abs(dy) > Math.abs(dx)) {
      // Swiping down scrolls the page up, and swiping up scrolls it down.
      send({ type: "scroll", notches: dy > 0 ? 3 : -3 });
    }
    start = null;
  });

  wrap.addEventListener("pointercancel", function () { clearTimeout(pressTimer); start = null; });

  document.querySelectorAll("button[data-key]").forEach(function (b) {
    b.onclick = function () { send({ type: "key", key: b.getAttribute("data-key") }); };
  });

  document.getElementById("typeBtn").onclick = function () {
    var text = prompt("Type this on the PC:");
    if (text) send({ type: "text", text: text });
  };

  document.getElementById("rightBtn").onclick = function () {
    rightNext = !rightNext;
    this.style.background = rightNext ? "#c0392b" : "#2d6cdf";
  };

  document.getElementById("pw").addEventListener("keydown", function (e) {
    if (e.key === "Enter") document.getElementById("go").click();
  });

  pollFrames();
})();
</script>
</body>
</html>`;

const MANIFEST = JSON.stringify({
  name: "Tether",
  short_name: "Tether",
  start_url: "/",
  display: "standalone",
  background_color: "#111111",
  theme_color: "#111111",
  icons: [{ src: "/icon.svg", sizes: "any", type: "image/svg+xml" }]
});

const ICON_SVG = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><rect width="100" height="100" rx="22" fill="#111"/><text x="50" y="68" font-size="58" font-family="system-ui, sans-serif" font-weight="700" fill="#2d6cdf" text-anchor="middle">T</text></svg>';

const ALLOWED_KEYS = ["enter", "backspace", "tab", "escape", "copy", "paste", "undo", "alttab"];

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/") {
      return new Response(VIEWER_HTML, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
    }
    if (url.pathname === "/manifest.webmanifest") {
      return new Response(MANIFEST, { headers: { "content-type": "application/manifest+json" } });
    }
    if (url.pathname === "/icon.svg") {
      return new Response(ICON_SVG, { headers: { "content-type": "image/svg+xml" } });
    }
    // Everything else goes to the single session object, which checks the password.
    const session = env.SESSION.get(env.SESSION.idFromName("main"));
    return session.fetch(request);
  }
};

export class Session {
  constructor(state, env) {
    this.env = env;
    this.frame = null;
    this.frameVersion = 0;
    this.lastHostSeen = 0;
    this.queue = [];
  }

  async fetch(request) {
    const url = new URL(request.url);
    const token = request.headers.get("x-token") || "";
    if (!this.env.TETHER_TOKEN || token !== this.env.TETHER_TOKEN) {
      return new Response("Wrong password", { status: 401 });
    }

    // PC side
    if (url.pathname === "/host/frame" && request.method === "POST") {
      this.frame = await request.arrayBuffer();
      this.frameVersion++;
      this.lastHostSeen = Date.now();
      return new Response("ok");
    }
    if (url.pathname === "/host/commands" && request.method === "GET") {
      this.lastHostSeen = Date.now();
      const pending = this.queue.splice(0, this.queue.length);
      return Response.json(pending);
    }

    // Phone side
    if (url.pathname === "/frame" && request.method === "GET") {
      if (!this.frame || Date.now() - this.lastHostSeen > 10000) {
        return new Response("PC offline", { status: 404 });
      }
      const tag = '"' + this.frameVersion + '"';
      // If the phone already has this exact frame, don't send it again.
      if (request.headers.get("if-none-match") === tag) {
        return new Response(null, { status: 304, headers: { "etag": tag } });
      }
      return new Response(this.frame, {
        headers: { "content-type": "image/jpeg", "cache-control": "no-store", "etag": tag }
      });
    }
    if (url.pathname === "/command" && request.method === "POST") {
      let cmd;
      try { cmd = await request.json(); } catch (e) { return new Response("Bad command", { status: 400 }); }
      if (!this.validCommand(cmd)) return new Response("Bad command", { status: 400 });
      if (this.queue.length > 50) this.queue.shift();
      this.queue.push(cmd);
      return new Response("ok");
    }

    return new Response("Not found", { status: 404 });
  }

  validCommand(cmd) {
    if (!cmd || typeof cmd !== "object") return false;
    if (cmd.type === "click") {
      return typeof cmd.x === "number" && typeof cmd.y === "number" &&
        cmd.x >= 0 && cmd.x <= 1 && cmd.y >= 0 && cmd.y <= 1 &&
        (cmd.button === "left" || cmd.button === "right");
    }
    if (cmd.type === "scroll") return typeof cmd.notches === "number" && Math.abs(cmd.notches) <= 10;
    if (cmd.type === "key") return ALLOWED_KEYS.indexOf(cmd.key) !== -1;
    if (cmd.type === "text") return typeof cmd.text === "string" && cmd.text.length > 0 && cmd.text.length <= 500;
    return false;
  }
}
