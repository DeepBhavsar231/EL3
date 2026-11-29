const initialRequests = [
  { id: "REQ-104", category: "Medical assistance", details: "Request for basic first aid supplies.", priority: "high", state: "Unassigned", received: "09:42", stage: "Awaiting coordinator review" },
  { id: "REQ-103", category: "Flood support", details: "Household needs drinking water and dry blankets.", priority: "high", state: "Unassigned", received: "09:31", stage: "Awaiting coordinator review" },
  { id: "REQ-102", category: "Evacuation help", details: "Help requested carrying essential supplies.", priority: "medium", state: "Assigned", received: "09:14", stage: "Assigned to a demo responder" },
];
const initialApplicants = [
  { id: "Applicant 01", applied: "14 min ago", note: "Requests rescue-agent access for coordinator review.", status: "Pending" },
  { id: "Applicant 02", applied: "32 min ago", note: "Requests rescue-agent access for coordinator review.", status: "Pending" },
];
const initialAgents = [
  { name: "Responder 01", availability: "Available" }, { name: "Responder 02", availability: "Available" },
  { name: "Responder 03", availability: "Unavailable" }, { name: "Responder 04", availability: "Available" },
];
const initialResources = [
  { category: "Drinking water", title: "Bottled water", detail: "Capacity: 120 units · Updated 09:20", available: true, icon: "◉" },
  { category: "Food", title: "Shelf-stable food", detail: "Capacity: 45 kits · Updated 09:05", available: true, icon: "◇" },
  { category: "Medical supplies", title: "Basic first aid kits", detail: "Capacity: 18 kits · Updated 08:57", available: true, icon: "＋" },
  { category: "Shelter", title: "Temporary shelter spaces", detail: "Capacity: 24 spaces · Updated 08:48", available: true, icon: "⌂" },
  { category: "Charging", title: "Device charging", detail: "Capacity: 10 ports · Updated 08:26", available: false, icon: "ϟ" },
  { category: "Drinking water", title: "Water purification tablets", detail: "Capacity: 60 packs · Updated 08:11", available: true, icon: "◉" },
];
let requests = structuredClone(initialRequests);
let applicants = structuredClone(initialApplicants);
let agents = structuredClone(initialAgents);
let resources = structuredClone(initialResources);
let activeFilter = "all";
let toastTimer;

const $ = (selector, root = document) => root.querySelector(selector);
const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];
const safe = (value) => String(value).replace(/[&<>"']/g, (char) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[char]);
const categoryIcon = (category) => ({ "Medical assistance": "＋", "Flood support": "≈", "Evacuation help": "↗", "Drinking water": "◉", Food: "◇", "Medical supplies": "＋", Shelter: "⌂", Charging: "ϟ" })[category] || "⌁";

function toast(message) {
  const node = $("#toast"); node.textContent = message; node.classList.add("show");
  clearTimeout(toastTimer); toastTimer = setTimeout(() => node.classList.remove("show"), 2600);
}
function updateCounters() {
  $("#request-count").textContent = requests.filter((item) => item.state !== "Resolved").length;
  $("#applicant-count").textContent = applicants.filter((item) => item.status === "Pending").length;
  $("#metric-requests").textContent = String(requests.filter((item) => item.state !== "Resolved").length).padStart(2, "0");
  $("#metric-applicants").textContent = String(applicants.filter((item) => item.status === "Pending").length).padStart(2, "0");
  $("#metric-agents").textContent = String(agents.length).padStart(2, "0");
  $("#metric-resources").textContent = String(resources.length).padStart(2, "0");
  $("#pending-label").textContent = `${applicants.filter((item) => item.status === "Pending").length} pending`;
}
function renderOverview() {
  $("#overview-requests").innerHTML = requests.slice(0, 3).map((item) => `
    <article class="request-row" data-request="${safe(item.id)}" tabindex="0" role="button" aria-label="Review ${safe(item.id)}, ${safe(item.category)}">
      <span class="request-symbol">${categoryIcon(item.category)}</span><span><span class="request-title">${safe(item.category)}</span><span class="request-meta">${safe(item.id)} · ${safe(item.received)} · ${safe(item.state)}</span></span><span class="priority ${safe(item.priority)}">${safe(item.priority)}</span>
    </article>`).join("") || emptyMessage("No open requests", "New synchronized SOS requests will appear here.");
  $("#overview-applicants").innerHTML = applicants.filter((item) => item.status === "Pending").slice(0, 2).map((item) => `
    <div class="applicant-row"><span class="applicant-avatar">A</span><div><div class="applicant-name">${safe(item.id)}</div><div class="applicant-meta">Applied ${safe(item.applied)}</div></div><button class="mini-review" data-applicant="${safe(item.id)}" type="button">Review</button></div>`).join("") || emptyMessage("No pending applications", "New requests appear after backend connection.");
  const shown = resources.slice(0, 4);
  $("#overview-resources").innerHTML = shown.map((item) => `<div class="resource-mini"><span class="resource-mini-icon">${item.icon}</span><span><strong>${safe(item.category)}</strong><small>${item.available ? "Available" : "Currently unavailable"}</small></span></div>`).join("");
  updateCounters();
}
function emptyMessage(title, detail) { return `<div class="empty-state"><strong>${safe(title)}</strong><p>${safe(detail)}</p></div>`; }
function renderRequests() {
  const query = $("#request-search").value.trim().toLowerCase();
  const filtered = requests.filter((item) => (activeFilter === "all" || (activeFilter === "unassigned" ? item.state === "Unassigned" : item.state === "Assigned")) && `${item.id} ${item.category} ${item.state}`.toLowerCase().includes(query));
  $("#requests-table").innerHTML = filtered.map((item) => `<tr data-request="${safe(item.id)}" tabindex="0"><td><span class="table-title">${safe(item.id)}</span><span class="table-sub">${safe(item.details)}</span></td><td>${safe(item.category)}</td><td><span class="priority ${safe(item.priority)}">${safe(item.priority)}</span></td><td><span class="status-pill ${item.state === "Assigned" ? "assigned" : "pending"}"><i></i>${safe(item.state)}</span></td><td>${safe(item.received)}</td><td>→</td></tr>`).join("") || `<tr><td colspan="6">${emptyMessage("No matching requests", "Try another filter or search term.")}</td></tr>`;
  $("#request-total").textContent = `Showing ${filtered.length} of ${requests.length} requests`;
  const counts = { all: requests.length, unassigned: requests.filter((item) => item.state === "Unassigned").length, assigned: requests.filter((item) => item.state === "Assigned").length };
  $$(".filter-tab").forEach((tab) => { const count = tab.querySelector("span"); if (count) count.textContent = counts[tab.dataset.filter]; });
}
function renderResponders() {
  const pending = applicants.filter((item) => item.status === "Pending");
  $("#applications-list").innerHTML = pending.map((item) => `<article class="application-card"><div class="application-identity"><span class="applicant-avatar">A</span><div><div class="applicant-name">${safe(item.id)}</div><div class="applicant-meta">Applied ${safe(item.applied)}</div></div></div><p class="application-reason">${safe(item.note)}<br><span class="applicant-meta">Identity review is not included in this preview.</span></p><div class="application-actions"><button class="approve-button" data-decision="approve" data-applicant="${safe(item.id)}" type="button">Approve</button><button class="reject-button" data-decision="reject" data-applicant="${safe(item.id)}" type="button">Decline</button></div></article>`).join("") || emptyMessage("No pending applications", "This synthetic queue is clear.");
  $("#approved-grid").innerHTML = agents.map((item) => `<div class="agent-card"><span class="applicant-avatar">R</span><div><strong>${safe(item.name)}</strong><small>${safe(item.availability)} · Demo account</small></div></div>`).join("");
  updateCounters();
}
function renderResources() {
  const categories = ["Drinking water", "Food", "Medical supplies", "Shelter", "Charging"];
  $("#resource-categories").innerHTML = categories.map((category) => `<article class="category-tile"><span>${categoryIcon(category)}</span><strong>${safe(category)}</strong><small>${resources.filter((item) => item.category === category).length} listings</small></article>`).join("");
  $("#resource-cards").innerHTML = resources.map((item) => `<article class="resource-card"><span class="resource-mini-icon">${item.icon}</span><span><strong>${safe(item.title)}</strong><small>${safe(item.category)} · ${safe(item.detail)}</small></span><span class="${item.available ? "available" : "unavailable"}">${item.available ? "Available" : "Unavailable"}</span></article>`).join("") || emptyMessage("No listings", "Add a synthetic listing to preview the resource board.");
  updateCounters();
}
function renderAll() { renderOverview(); renderRequests(); renderResponders(); renderResources(); }

const viewMeta = {
  overview: ["Coordination desk", "A clear view of incoming requests, responder readiness and open needs."],
  requests: ["SOS requests", "Review synchronized emergency requests and demo assignment status."],
  responders: ["Rescue agents", "Review access requests and responder readiness in this preview."],
  resources: ["Community resources", "Review available supplies and service listings in this preview."],
};
function showView(name) {
  $$(".view-panel").forEach((panel) => panel.classList.add("hidden"));
  $(`#${name}-view`).classList.remove("hidden");
  $$(".nav-item").forEach((button) => button.classList.toggle("active", button.dataset.view === name));
  $("#crumb-current").textContent = name.toUpperCase();
  $("#page-title").textContent = viewMeta[name][0]; $("#page-subtitle").textContent = viewMeta[name][1];
  $("#export-button").classList.toggle("hidden", name !== "overview");
  history.replaceState(null, "", `#${name}`);
  if (name === "requests") renderRequests();
  if (name === "responders") renderResponders();
  if (name === "resources") renderResources();
  window.scrollTo({ top: 0, behavior: "smooth" });
}
function openRequest(id) {
  const item = requests.find((request) => request.id === id); if (!item) return;
  $("#dialog-content").innerHTML = `<div class="dialog-kicker">SYNTHETIC REQUEST · ${safe(item.id)}</div><h2 class="dialog-title">${safe(item.category)}</h2><span class="priority ${safe(item.priority)}">${safe(item.priority)} priority</span><p class="dialog-copy">${safe(item.details)}</p><p class="dialog-copy">Received ${safe(item.received)} · ${safe(item.stage)}.</p>${item.state === "Unassigned" ? `<div class="dialog-actions"><button class="approve-button" data-assign="${safe(item.id)}" type="button">Assign demo responder</button><button class="reject-button" data-resolve="${safe(item.id)}" type="button">Close preview request</button></div>` : `<div class="dialog-actions"><button class="reject-button" data-resolve="${safe(item.id)}" type="button">Close preview request</button></div>`}`;
  $("#detail-dialog").showModal();
}
function openApplicant(id) {
  const item = applicants.find((application) => application.id === id); if (!item) return;
  $("#dialog-content").innerHTML = `<div class="dialog-kicker">SYNTHETIC APPLICATION</div><h2 class="dialog-title">${safe(item.id)}</h2><span class="status-pill pending"><i></i>${safe(item.status)}</span><p class="dialog-copy">${safe(item.note)} This preview contains no applicant identity details. Approval here only changes the synthetic screen state.</p>${item.status === "Pending" ? `<div class="dialog-actions"><button class="approve-button" data-decision="approve" data-applicant="${safe(item.id)}" type="button">Approve preview</button><button class="reject-button" data-decision="reject" data-applicant="${safe(item.id)}" type="button">Decline</button></div>` : ""}`;
  $("#detail-dialog").showModal();
}
function decideApplicant(id, decision) {
  const item = applicants.find((application) => application.id === id); if (!item || item.status !== "Pending") return;
  item.status = decision === "approve" ? "Approved" : "Declined";
  if (decision === "approve") agents.push({ name: `Responder ${String(agents.length + 1).padStart(2, "0")}`, availability: "Unavailable" });
  $("#detail-dialog").close(); renderAll();
  toast(`${id} ${decision === "approve" ? "approved" : "declined"} in preview only.`);
}
function assignRequest(id) {
  const item = requests.find((request) => request.id === id); if (!item) return;
  item.state = "Assigned"; item.stage = "Assigned to a demo responder";
  $("#detail-dialog").close(); renderAll(); toast("Demo request assigned in this preview only.");
}
function addResource() {
  $("#dialog-content").innerHTML = `<div class="dialog-kicker">LOCAL PREVIEW</div><h2 class="dialog-title">Add a resource listing</h2><p class="dialog-copy">This adds synthetic data to the current browser preview only.</p><form id="resource-form" class="resource-form"><label>Resource name<input name="title" required maxlength="80" placeholder="Example: bottled water"></label><label>Category<select name="category"><option>Drinking water</option><option>Food</option><option>Medical supplies</option><option>Shelter</option><option>Charging</option></select></label><label>Availability<select name="available"><option value="true">Available</option><option value="false">Unavailable</option></select></label><div class="dialog-actions"><button class="approve-button" type="submit">Add to preview</button><button class="reject-button" id="cancel-resource" type="button">Cancel</button></div></form>`;
  $("#detail-dialog").showModal();
}
function exportOverview() {
  const rows = [["Synthetic ID", "Category", "Priority", "Status", "Received"], ...requests.map((item) => [item.id, item.category, item.priority, item.state, item.received])];
  const csv = rows.map((row) => row.map((value) => `"${String(value).replaceAll('"', '""')}"`).join(",")).join("\r\n");
  const link = document.createElement("a"); link.href = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8" })); link.download = "relayaid-preview-overview.csv"; link.click(); URL.revokeObjectURL(link.href);
  toast("Synthetic preview overview exported to this device.");
}

document.addEventListener("click", (event) => {
  const nav = event.target.closest("[data-view]"); if (nav) return showView(nav.dataset.view);
  const open = event.target.closest("[data-open]"); if (open) return showView(open.dataset.open);
  const review = event.target.closest("[data-applicant]");
  if (review && !event.target.dataset.decision) return openApplicant(review.dataset.applicant);
  const decision = event.target.closest("[data-decision]"); if (decision) return decideApplicant(decision.dataset.applicant, decision.dataset.decision);
  const request = event.target.closest("[data-request]"); if (request) return openRequest(request.dataset.request);
  const assign = event.target.closest("[data-assign]"); if (assign) return assignRequest(assign.dataset.assign);
  const resolve = event.target.closest("[data-resolve]"); if (resolve) { const item = requests.find((row) => row.id === resolve.dataset.resolve); if (item) item.state = "Resolved"; $("#detail-dialog").close(); renderAll(); return toast("Request closed in preview only."); }
  if (event.target.closest("#dialog-close") || event.target.closest("#cancel-resource")) $("#detail-dialog").close();
  if (event.target.closest("#reset-demo")) { requests = structuredClone(initialRequests); applicants = structuredClone(initialApplicants); agents = structuredClone(initialAgents); resources = structuredClone(initialResources); renderAll(); showView("overview"); toast("Preview data has been reset."); }
  if (event.target.closest("#export-button")) exportOverview();
  if (event.target.closest("#add-resource")) addResource();
  if (event.target.closest("#dismiss-note")) $(".preview-note").remove();
  if (event.target.closest("#notifications")) toast("There are no live alerts in this preview.");
});
document.addEventListener("submit", (event) => {
  if (event.target.id !== "resource-form") return;
  event.preventDefault(); const values = new FormData(event.target);
  const title = String(values.get("title")).trim(); if (!title) return;
  resources.unshift({ category: String(values.get("category")), title, detail: "Added just now · Preview only", available: values.get("available") === "true", icon: categoryIcon(String(values.get("category"))) });
  $("#detail-dialog").close(); renderAll(); toast("Synthetic resource added to this preview.");
});
$("#request-search").addEventListener("input", renderRequests);
$("#request-filters").addEventListener("click", (event) => { const button = event.target.closest("[data-filter]"); if (!button) return; activeFilter = button.dataset.filter; $$(".filter-tab").forEach((tab) => tab.classList.toggle("selected", tab === button)); renderRequests(); });
$("#detail-dialog").addEventListener("click", (event) => { if (event.target === event.currentTarget) event.currentTarget.close(); });
$("#detail-dialog").addEventListener("cancel", () => $("#dialog-content").replaceChildren());
document.addEventListener("keydown", (event) => { const row = event.target.closest("[data-request]"); if (row && (event.key === "Enter" || event.key === " ")) { event.preventDefault(); openRequest(row.dataset.request); } });
renderAll();
const requestedView = location.hash.slice(1); if (viewMeta[requestedView]) showView(requestedView);
