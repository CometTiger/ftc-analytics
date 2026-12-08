const GRAPHQL_URL = "https://" + "api.ftcscout.org" + "/graphql";
const REST_EVENTS_URL = "https://" + "api.ftcscout.org" + "/rest/v1/events/";
let globalCache = [];

const setStatus = (msg) => { document.getElementById("status-text").textContent = msg; };

// Navigation tabs
document.querySelectorAll(".nav-btn").forEach(btn => {
  btn.addEventListener("click", () => {
    document.querySelectorAll(".nav-btn, .view").forEach(el => el.classList.remove("active"));
    btn.classList.add("active");
    document.getElementById(btn.dataset.target).classList.add("active");
  });
});

document.querySelectorAll(".sub-tab").forEach(btn => {
  btn.addEventListener("click", () => {
    document.querySelectorAll(".sub-tab, .sub-view").forEach(el => el.classList.remove("active"));
    btn.classList.add("active");
    document.getElementById("sub-" + btn.dataset.sub).classList.add("active");
  });
});

function runJavaSolver(teamMap, rawMatches, lambda) {
  const teams = Object.entries(teamMap).map(([num, info]) => ({
    number: parseInt(num),
    name: info.name || `Team ${num}`,
    country: info.country || "",
    region: info.region || ""
  }));

  const matches = [];
  for (const m of rawMatches) {
    if (!m.hasBeenPlayed || !m.scores || !m.teams) continue;
    const redNp = m.scores.red?.totalPointsNp ?? m.scores.redTotalPointsNp;
    const blueNp = m.scores.blue?.totalPointsNp ?? m.scores.blueTotalPointsNp;
    if (redNp == null || blueNp == null) continue;

    const red = [], blue = [];
    for (const t of m.teams) {
      const st = t.station || "";
      if (st.includes("Surrogate") || st.includes("NotOnField")) continue;
      if (t.alliance === "Red") red.push(t.teamNumber);
      else if (t.alliance === "Blue") blue.push(t.teamNumber);
    }
    if (red.length && blue.length) matches.push({ red, blue, redNp, blueNp });
  }

  return JSON.parse(window.solvePayloadJson(JSON.stringify({ teams, matches }), lambda));
}

// 1. Load Global / Regional Rankings
async function loadGlobalRankings() {
  const season = parseInt(document.getElementById("global-season").value);
  const region = document.getElementById("global-region").value;
  const regionArg = region !== "ALL" ? `, region: ${region}` : "";

  setStatus("Fetching events...");
  const query = `query { teamsSearch(limit: 15000) { number name location { country } } eventsSearch(season: ${season}, hasMatches: true, limit: 2000${regionArg}) { code regionCode } }`;

  const res = await fetch(GRAPHQL_URL, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ query })
  });
  const { data } = await res.json();

  const teamMap = {};
  (data.teamsSearch || []).forEach(t => {
    teamMap[t.number] = { name: t.name || `Team ${t.number}`, country: t.location?.country || "" };
  });

  const events = data.eventsSearch || [];
  const allMatches = [];
  let done = 0;

  for (let i = 0; i < events.length; i += 12) {
    const slice = events.slice(i, i + 12);
    await Promise.all(slice.map(async ev => {
      try {
        const mRes = await fetch(`${REST_EVENTS_URL}${season}/${ev.code}/matches`);
        const matches = await mRes.json();
        if (Array.isArray(matches)) {
          matches.forEach(m => {
            allMatches.push(m);
            (m.teams || []).forEach(mt => {
              if (!teamMap[mt.teamNumber]) teamMap[mt.teamNumber] = { name: `Team ${mt.teamNumber}` };
              teamMap[mt.teamNumber].region = ev.regionCode || "";
            });
          });
        }
      } catch (_) {}
      done++;
      setStatus(`Loaded ${done}/${events.length}`);
    }));
  }

  setStatus("Solving ratings...");
  globalCache = runJavaSolver(teamMap, allMatches, 0.25);
  renderGlobalTable();
  setStatus(`${globalCache.length} teams`);
}

function renderGlobalTable() {
  const q = document.getElementById("global-search").value.trim().toLowerCase();
  const season = parseInt(document.getElementById("global-season").value);
  const tbody = document.getElementById("global-tbody");
  tbody.innerHTML = "";

  globalCache
    .filter(t => t.matches >= 1 && (!q || String(t.number).includes(q) || t.name.toLowerCase().includes(q)))
    .slice(0, 250)
    .forEach(t => {
      const tr = document.createElement("tr");
      tr.innerHTML = `<td>${t.rank}</td><td><strong>${t.number}</strong> ${t.name}</td><td>${t.eaoc}</td><td>${t.eadc}</td><td>${t.eanc}</td>`;
      tr.onclick = () => openTeamProfile(t.number, season);
      tbody.appendChild(tr);
    });
}
// 2. Load Single Event (Ratings, Quals & Playoffs)
async function loadEvent() {
  const season = parseInt(document.getElementById("event-season").value);
  const code = document.getElementById("event-code").value.trim().toUpperCase();
  if (!code) return;

  setStatus(`Loading ${code}...`);
  const gQuery = `query { eventByCode(season: ${season}, code: "${code}") { regionCode teams { teamNumber team { name } } } }`;
  const [gRes, mRes] = await Promise.all([
    fetch(GRAPHQL_URL, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ query: gQuery }) }),
    fetch(`${REST_EVENTS_URL}${season}/${code}/matches`)
  ]);

  const gData = (await gRes.json()).data?.eventByCode;
  const matches = await mRes.json();
  if (!gData || !Array.isArray(matches)) { setStatus("Event not found"); return; }

  const teamMap = {};
  (gData.teams || []).forEach(t => {
    teamMap[t.teamNumber] = { name: t.team?.name || `Team ${t.teamNumber}`, region: gData.regionCode || "" };
  });

  const ratings = runJavaSolver(teamMap, matches, 0.05);
  const evBody = document.getElementById("event-tbody");
  evBody.innerHTML = "";
  ratings.forEach(t => {
    const tr = document.createElement("tr");
    tr.innerHTML = `<td>${t.rank}</td><td><strong>${t.number}</strong> ${t.name}</td><td>${t.eaoc}</td><td>${t.eadc}</td><td>${t.eanc}</td>`;
    tr.onclick = () => openTeamProfile(t.number, season);
    evBody.appendChild(tr);
  });

  const qBody = document.getElementById("quals-tbody");
  const pList = document.getElementById("playoffs-list");
  qBody.innerHTML = "";
  pList.innerHTML = "";
  let qNum = 1, pNum = 1;

  matches.forEach(m => {
    const red = (m.teams || []).filter(t => t.alliance === "Red").map(t => t.teamNumber).join(" • ");
    const blue = (m.teams || []).filter(t => t.alliance === "Blue").map(t => t.teamNumber).join(" • ");
    const rPts = m.scores?.red?.totalPoints ?? m.scores?.redTotalPoints ?? 0;
    const bPts = m.scores?.blue?.totalPoints ?? m.scores?.blueTotalPoints ?? 0;
    const scoreTxt = m.hasBeenPlayed ? `${rPts} - ${bPts}` : "—";

    if ((m.tournamentLevel || "Quals") === "Quals") {
      const tr = document.createElement("tr");
      const cls = m.hasBeenPlayed ? (rPts > bPts ? "win-red" : bPts > rPts ? "win-blue" : "") : "";
      tr.innerHTML = `<td>Q-${qNum++}</td><td class="right">${red}</td><td class="center ${cls}">${scoreTxt}</td><td>${blue}</td>`;
      qBody.appendChild(tr);
    } else {
      const card = document.createElement("div");
      card.className = "match-card";
      card.innerHTML = `<div class="kpi-lbl">PLAYOFF M${pNum++}</div>
        <div class="alliance-line red-stripe ${m.hasBeenPlayed && rPts > bPts ? "winner-bg" : ""}"><span>${red}</span><span>${m.hasBeenPlayed ? rPts : "—"}</span></div>
        <div class="alliance-line blue-stripe ${m.hasBeenPlayed && bPts > rPts ? "winner-bg" : ""}"><span>${blue}</span><span>${m.hasBeenPlayed ? bPts : "—"}</span></div>`;
      pList.appendChild(card);
    }
  });
  setStatus(`${code} loaded`);
}

// 3. Load Team Profile
async function openTeamProfile(num, season) {
  document.querySelectorAll(".nav-btn, .view").forEach(el => el.classList.remove("active"));
  document.querySelector('[data-target="view-team"]').classList.add("active");
  document.getElementById("view-team").classList.add("active");
  document.getElementById("team-number").value = num;
  document.getElementById("team-season").value = season;
  await loadTeamProfile();
}

async function loadTeamProfile() {
  const num = parseInt(document.getElementById("team-number").value);
  const season = parseInt(document.getElementById("team-season").value);
  if (!num) return;

  setStatus(`Loading Team ${num}...`);
  const cached = globalCache.find(t => t.number === num);
  document.getElementById("kpi-rank").textContent = cached ? `#${cached.rank}` : "—";
  document.getElementById("kpi-eaoc").textContent = cached ? cached.eaoc : "—";
  document.getElementById("kpi-eadc").textContent = cached ? cached.eadc : "—";
  document.getElementById("kpi-eanc").textContent = cached ? cached.eanc : "—";

  const query = `query { teamByNumber(number: ${num}) { name location { city state country } events(season: ${season}) { eventCode event { name } stats { ... on TeamEventStats${season} { rank opr { totalPointsNp } } } } } }`;
  const res = await fetch(GRAPHQL_URL, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ query }) });
  const team = (await res.json()).data?.teamByNumber;
  if (!team) { setStatus("Team not found"); return; }

  document.getElementById("team-name").textContent = `${num} — ${team.name || "Team " + num}`;
  const loc = [team.location?.city, team.location?.state, team.location?.country].filter(Boolean).join(", ");
  document.getElementById("team-loc").textContent = loc || "Location Unknown";

  const list = document.getElementById("team-events-list");
  list.innerHTML = "";
  let w = 0, l = 0, t = 0, high = 0;

  for (const ev of (team.events || [])) {
    const opr = ev.stats?.opr?.totalPointsNp ? ev.stats.opr.totalPointsNp.toFixed(1) : "—";
    const card = document.createElement("div");
    card.className = "match-card";
    card.innerHTML = `<strong>${ev.event?.name || ev.eventCode}</strong><p class="kpi-lbl" style="margin-top:4px;">Rank #${ev.stats?.rank || "—"}  •  OPR (NP): ${opr}</p>`;
    list.appendChild(card);

    try {
      const mRes = await fetch(`${REST_EVENTS_URL}${season}/${ev.eventCode}/matches`);
      const matches = await mRes.json();
      if (Array.isArray(matches)) {
        matches.forEach(m => {
          if (!m.hasBeenPlayed) return;
          const me = (m.teams || []).find(x => x.teamNumber === num);
          if (!me) return;
          const rNp = m.scores?.red?.totalPointsNp ?? m.scores?.redTotalPointsNp ?? 0;
          const bNp = m.scores?.blue?.totalPointsNp ?? m.scores?.blueTotalPointsNp ?? 0;
          const own = me.alliance === "Red" ? rNp : bNp;
          const opp = me.alliance === "Red" ? bNp : rNp;
          if (own > high) high = own;
          if (own > opp) w++; else if (own < opp) l++; else t++;
        });
      }
    } catch (_) {}
  }

  document.getElementById("kpi-wlt").textContent = `${w}-${l}-${t}`;
  document.getElementById("kpi-high").textContent = high > 0 ? high : "—";
  setStatus(`Team ${num} loaded`);
}

document.getElementById("btn-load-global").onclick = loadGlobalRankings;
document.getElementById("global-search").oninput = renderGlobalTable;
document.getElementById("btn-load-event").onclick = loadEvent;
document.getElementById("btn-load-team").onclick = loadTeamProfile;

loadGlobalRankings();
