(() => {
  const hostEl = document.getElementById("hostValue");
  const protocolEl = document.getElementById("protocolBadge");
  const clockEl = document.getElementById("clockValue");
  const dateEl = document.getElementById("dateValue");
  const pingBtn = document.getElementById("pingBtn");
  const pingResult = document.getElementById("pingResult");
  const pingDetail = document.getElementById("pingDetail");

  if (hostEl) {
    hostEl.textContent = window.location.host || "localhost";
  }
  if (protocolEl) {
    const isHttps = window.location.protocol === "https:";
    protocolEl.textContent = isHttps
      ? "Encrypted HTTPS via Cloudflare Edge"
      : "Local HTTP (" + window.location.protocol + ")";
  }

  function updateClock() {
    const now = new Date();
    if (clockEl) clockEl.textContent = now.toLocaleTimeString();
    if (dateEl) dateEl.textContent = now.toLocaleDateString(undefined, {
      weekday: "short",
      year: "numeric",
      month: "short",
      day: "numeric"
    });
  }
  updateClock();
  setInterval(updateClock, 1000);

  let count = 0;
  if (pingBtn) {
    pingBtn.addEventListener("click", async () => {
      const start = performance.now();
      pingResult.textContent = "Fetching...";
      try {
        const res = await fetch(`./data/status.json?n=${++count}`, { cache: "no-store" });
        const data = await res.json();
        const ms = Math.round(performance.now() - start);
        pingResult.textContent = `200 OK (${ms} ms)`;
        pingDetail.textContent = `${data.app} • ${data.engine} • Ping #${count}`;
      } catch (err) {
        pingResult.textContent = "Request Failed";
        pingDetail.textContent = String(err);
      }
    });
  }
})();
