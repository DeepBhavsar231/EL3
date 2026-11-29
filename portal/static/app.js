let adminToken = null;
let incidents = [];
let applicants = [];
let agents = [];
let inactiveAgents = [];
let resources = [];
let summary = { openRequests: 0, pendingAgents: 0, approvedAgents: 0, resources: 0 };
let activeFilter = "all";
let toastTimer;

const $ = (selector, root = document) => root.querySelector(selector);
const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];
const safe = (value) => String(value ?? "").replace(/[&<>"']/g, (char) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[char]);
const categoryLabels = { MEDICAL: "Medical assistance", TRAPPED: "Trapped / assistance", FLOOD: "Flood support", FIRE: "Fire", EVACUATION: "Evacuation help", OTHER: "Other" };
const resourceLabels = { DRINKING_WATER: "Drinking water", FOOD: "Food", MEDICAL_SUPPLIES: "Medical supplies", SHELTER: "Shelter", CHARGING: "Charging", OTHER: "Other" };
const stageLabels = { SYNCHRONIZED_WITH_BACKEND: "Received by server", ACKNOWLEDGED: "Acknowledged", ASSIGNED: "Assigned", IN_PROGRESS: "In progress", RESOLVED: "Resolved" };
const categoryIcon = (category) => ({ "Medical assistance": "＋", "Trapped / assistance": "⌁", "Flood support": "≈", Fire: "△", "Evacuation help": "↗", "Drinking water": "◉", Food: "◇", "Medical supplies": "＋", Shelter: "⌂", Charging: "ϟ" })[category] || "⌁";
const formatTime = (timestamp) => new Intl.DateTimeFormat(undefined, { day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" }).format(new Date(timestamp));
const endpoint = (path) => `/v1/admin/${path}`;

function toast(message) {
  const node = $("#toast"); node.textContent = message; node.classList.add("show");
  clearTimeout(toastTimer); toastTimer = setTimeout(() => node.classList.remove("show"), 2800);
}
async function request(path, { method = "GET", body } = {}) {
  let response;
  try {
    response = await fetch(path, { method, headers: { ...(adminToken ? { Authorization: `Bearer ${adminToken}` } : {}), ...(body ? { "Content-Type": "application/json" } : {}) }, ...(body ? { body: JSON.stringify(body) } : {}), cache: "no-store" });
  } catch {
    throw new Error("The server could not be reached. Check that RelayAid is running and try again.");
  }
  let payload = {};
  try { payload = await response.json(); } catch { /* Use a safe generic message below. */ }
  if (response.status === 401 && adminToken) { signOut(false); throw new Error("Your coordinator session expired. Please sign in again."); }
  if (!response.ok) throw new Error(response.status === 401 ? "Account or password was not accepted." : payload.detail || "The server could not complete that action.");
  return payload;
}
function normalizeIncidents(items) {
  return items.map((item) => {
    const resolved = item.events.some((event) => event.stage === "RESOLVED");
    const rawState = item.assignment?.state || "";
    const state = resolved ? "Resolved" : !rawState || rawState === "REJECTED" ? "Unassigned" : "Assigned";
    const priority = item.assignment && rawState !== "REJECTED" ? item.assignment.priority : "Not set";
    return { ...item, displayId: item.id.slice(0, 8).toUpperCase(), categoryLabel: categoryLabels[item.category] || item.category,
      state, priority, received: formatTime(item.createdAt), detail: item.description || "No description provided.",
      assignmentAgent: state === "Assigned" ? item.assignment?.agent || "" : "", stage: item.events.map((event) => stageLabels[event.stage] || event.stage) };
  });
}
function normalizeResources(items) {
  return items.map((item) => ({ ...item, categoryLabel: resourceLabels[item.category] || item.category,
    title: item.description, detail: `${item.quantity == null ? "Quantity not specified" : `Quantity: ${item.quantity}`} · Updated ${formatTime(item.updatedAt)}`,
    icon: categoryIcon(resourceLabels[item.category] || item.category) }));
}
async function refreshData(showNotice = false) {
  const [summaryData, incidentData, agentData, resourceData] = await Promise.all([
    request(endpoint("summary")), request(endpoint("incidents")), request(endpoint("agents")), request(endpoint("resources")),
  ]);
  summary = summaryData;
  incidents = normalizeIncidents(incidentData.items);
  applicants = agentData.pending.map((item) => ({ ...item, backendId: item.id, id: item.label,
    applied: formatTime(item.appliedAt), note: "Requested rescue-agent access. Coordinator review is required.", status: "Pending" }));
  agents = agentData.agents.map((item) => ({ ...item, name: item.label, availability: item.available ? "Available" : "Unavailable" }));
  inactiveAgents = agentData.inactive.map((item) => ({ ...item, backendId: item.id }));
  resources = normalizeResources(resourceData.items);
  renderAll();
  if (showNotice) toast("Coordinator data refreshed.");
}
async function signIn(event) {
  event.preventDefault();
  const submit = $("#login-submit"); const error = $("#login-error");
  submit.disabled = true; submit.textContent = "Signing in…"; error.classList.add("hidden");
  const account = $("#login-account").value.trim(); const password = $("#login-password").value;
  try {
    const session = await fetch("/v1/admin/login", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ account, password }), cache: "no-store" });
    const payload = await session.json().catch(() => ({}));
    if (!session.ok) throw new Error(session.status === 401 ? "Coordinator account or password was not accepted." : payload.detail || "Could not sign in.");
    adminToken = payload.accessToken;
    $("#login-password").value = "";
    await request(endpoint("session"));
    await refreshData();
    $("#login-page").classList.add("hidden"); $("#app-shell").classList.remove("hidden");
    showView("overview");
  } catch (failure) {
    adminToken = null; error.textContent = failure.message || "Could not sign in."; error.classList.remove("hidden");
  } finally {
    submit.disabled = false; submit.textContent = "Sign in";
  }
}
async function signOut(callServer = true) {
  if (callServer && adminToken) { try { await request("/v1/admin/logout", { method: "POST" }); } catch { /* Clear the local session even when offline. */ } }
  adminToken = null; incidents = []; applicants = []; agents = []; resources = [];
  $("#app-shell").classList.add("hidden"); $("#login-page").classList.remove("hidden");
  $("#login-account").focus();
}
function updateCounters() {
  $("#request-count").textContent = incidents.filter((item) => item.state !== "Resolved").length;
  $("#applicant-count").textContent = summary.pendingAgents;
  $("#metric-requests").textContent = String(summary.openRequests).padStart(2, "0");
  $("#metric-applicants").textContent = String(summary.pendingAgents).padStart(2, "0");
  $("#metric-agents").textContent = String(summary.approvedAgents).padStart(2, "0");
  $("#metric-resources").textContent = String(summary.resources).padStart(2, "0");
  $("#pending-label").textContent = `${summary.pendingAgents} pending`;
}
function emptyMessage(title, detail) { return `<div class="empty-state"><strong>${safe(title)}</strong><p>${safe(detail)}</p></div>`; }
function priorityChip(item) {
  if (item.priority === "Not set") return `<span class="subtle-label">Not assigned</span>`;
  const level = item.priority.toLowerCase();
  return `<span class="priority ${["high", "urgent"].includes(level) ? "high" : level === "medium" ? "medium" : "normal"}">${safe(item.priority)}</span>`;
}
function renderOverview() {
  $("#overview-requests").innerHTML = incidents.filter((item) => item.state !== "Resolved").slice(0, 4).map((item) => `
    <article class="request-row" data-request="${safe(item.id)}" tabindex="0" role="button" aria-label="Review request ${safe(item.displayId)}, ${safe(item.categoryLabel)}">
      <span class="request-symbol">${categoryIcon(item.categoryLabel)}</span><span><span class="request-title">${safe(item.categoryLabel)}</span><span class="request-meta">${safe(item.displayId)} · ${safe(item.received)} · ${safe(item.state)}</span></span>${priorityChip(item)}
    </article>`).join("") || emptyMessage("No synchronized requests", "Phone requests appear here after account sync reaches this server.");
  $("#overview-applicants").innerHTML = applicants.slice(0, 3).map((item) => `
    <div class="applicant-row"><span class="applicant-avatar">A</span><div><div class="applicant-name">${safe(item.id)}</div><div class="applicant-meta">Applied ${safe(item.applied)}</div></div><button class="mini-review" data-applicant="${safe(item.backendId)}" type="button">Review</button></div>`).join("") || emptyMessage("No pending applications", "New agent requests appear here for coordinator review.");
  $("#overview-resources").innerHTML = resources.slice(0, 4).map((item) => `<div class="resource-mini"><span class="resource-mini-icon">${item.icon}</span><span><strong>${safe(item.categoryLabel)}</strong><small>${item.available ? "Available" : "Currently unavailable"}</small></span></div>`).join("") || emptyMessage("No resource listings", "Coordinator and account listings appear after sync.");
  updateCounters();
}
function renderRequests() {
  const query = $("#request-search").value.trim().toLowerCase();
  const filtered = incidents.filter((item) => (activeFilter === "all" || (activeFilter === "unassigned" ? item.state === "Unassigned" : item.state === "Assigned")) && `${item.displayId} ${item.categoryLabel} ${item.state} ${item.detail}`.toLowerCase().includes(query));
  $("#requests-table").innerHTML = filtered.map((item) => `<tr data-request="${safe(item.id)}" tabindex="0"><td><span class="table-title">${safe(item.displayId)}</span><span class="table-sub">${safe(item.detail)}</span></td><td>${safe(item.categoryLabel)}</td><td>${priorityChip(item)}</td><td><span class="status-pill ${item.state === "Assigned" ? "assigned" : item.state === "Resolved" ? "approved" : "pending"}"><i></i>${safe(item.state)}</span></td><td>${safe(item.received)}</td><td>→</td></tr>`).join("") || `<tr><td colspan="6">${emptyMessage("No matching requests", "Try another filter or search term.")}</td></tr>`;
  $("#request-total").textContent = `Showing ${filtered.length} of ${incidents.length} requests`;
  const counts = { all: incidents.length, unassigned: incidents.filter((item) => item.state === "Unassigned").length, assigned: incidents.filter((item) => item.state === "Assigned").length };
  $$(".filter-tab").forEach((tab) => { const count = tab.querySelector("span"); if (count) count.textContent = counts[tab.dataset.filter]; });
}
function renderResponders() {
  $("#applications-list").innerHTML = applicants.map((item) => `<article class="application-card"><div class="application-identity"><span class="applicant-avatar">A</span><div><div class="applicant-name">${safe(item.id)}</div><div class="applicant-meta">Applied ${safe(item.applied)}</div></div></div><p class="application-reason">${safe(item.note)}<br><span class="applicant-meta">Verify eligibility through your approved coordinator process.</span></p><div class="application-actions"><button class="approve-button" data-decision="approve" data-applicant="${safe(item.backendId)}" type="button">Approve</button><button class="reject-button" data-decision="reject" data-applicant="${safe(item.backendId)}" type="button">Decline</button></div></article>`).join("") || emptyMessage("No pending applications", "New rescue-agent registrations appear here.");
  $("#pending-label").textContent = `${summary.pendingAgents} pending`;
  $("#approved-grid").innerHTML = agents.map((item) => `<div class="agent-card"><span class="applicant-avatar">R</span><div><strong>${safe(item.name)}</strong><small>${safe(item.availability)} · Approved responder</small></div><button class="agent-admin-action" data-agent-status="SUSPENDED" data-agent="${safe(item.id)}" type="button">Suspend</button></div>`).join("") || emptyMessage("No approved responders", "Approve an eligible rescue-agent application to add responders.");
  $("#inactive-list").innerHTML = inactiveAgents.map((item) => `<article class="application-card"><div class="application-identity"><span class="applicant-avatar">A</span><div><div class="applicant-name">${safe(item.label)}</div><div class="applicant-meta">${safe(item.status)}</div></div></div><p class="application-reason">This account cannot access rescue assignments while its status is ${safe(item.status.toLowerCase())}.</p><div class="application-actions"><button class="mini-review" data-agent-status="PENDING" data-agent="${safe(item.backendId)}" type="button">Return to pending</button></div></article>`).join("") || emptyMessage("No declined or suspended accounts", "Accounts needing reconsideration will appear here.");
  updateCounters();
}
function renderResources() {
  const categories = ["DRINKING_WATER", "FOOD", "MEDICAL_SUPPLIES", "SHELTER", "CHARGING"];
  $("#resource-categories").innerHTML = categories.map((key) => { const category = resourceLabels[key]; return `<article class="category-tile"><span>${categoryIcon(category)}</span><strong>${safe(category)}</strong><small>${resources.filter((item) => item.category === key).length} listings</small></article>`; }).join("");
  $("#resource-cards").innerHTML = resources.map((item) => `<article class="resource-card"><span class="resource-mini-icon">${item.icon}</span><span><strong>${safe(item.title)}</strong><small>${safe(item.categoryLabel)} · ${safe(item.detail)}</small></span><span class="${item.available ? "available" : "unavailable"}">${item.available ? "Available" : "Unavailable"}</span></article>`).join("") || emptyMessage("No listings", "A coordinator can add a listing, or accounts can sync resources.");
  updateCounters();
}
function renderAll() { renderOverview(); renderRequests(); renderResponders(); renderResources(); }

const viewMeta = {
  overview: ["Coordination desk", "Requests and resources synchronized to this server."],
  requests: ["SOS requests", "Review synchronized emergency requests and coordinator actions."],
  responders: ["Rescue agents", "Review registration requests and responder approval."],
  resources: ["Community resources", "Review resource listings synchronized to this server."],
};
function showView(name) {
  $$(".view-panel").forEach((panel) => panel.classList.add("hidden"));
  $(`#${name}-view`).classList.remove("hidden");
  $$(".nav-item").forEach((button) => button.classList.toggle("active", button.dataset.view === name));
  $("#crumb-current").textContent = name.toUpperCase();
  $("#page-title").textContent = viewMeta[name][0]; $("#page-subtitle").textContent = viewMeta[name][1];
  $("#refresh-overview").classList.toggle("hidden", name === "overview");
  history.replaceState(null, "", `#${name}`);
  if (name === "requests") renderRequests(); if (name === "responders") renderResponders(); if (name === "resources") renderResources();
  window.scrollTo({ top: 0, behavior: "smooth" });
}
function openRequest(id) {
  const item = incidents.find((request) => request.id === id); if (!item) return;
  const eventList = item.stage.length ? `<ul class="event-list">${item.stage.map((stage) => `<li>${safe(stage)}</li>`).join("")}</ul>` : `<p class="dialog-copy">No server evidence is recorded yet.</p>`;
  let actionMarkup = "";
  if (item.state === "Unassigned") {
    const choices = agents.map((agent) => `<option value="${safe(agent.id)}">${safe(agent.name)}</option>`).join("");
    actionMarkup = agents.length ? `<form id="assign-form" class="resource-form"><input type="hidden" name="incidentId" value="${safe(item.id)}"><label>Assign to<select name="agentId" required>${choices}</select></label><label>Coordinator priority<select name="priority"><option>LOW</option><option selected>MEDIUM</option><option>HIGH</option><option>URGENT</option></select></label><div class="dialog-actions"><button class="approve-button" type="submit">Assign responder</button></div></form>` : `<p class="dialog-copy">Approve an eligible rescue-agent account before assigning this request.</p>`;
  }
  const hasAcknowledgement = item.events.some((event) => event.stage === "ACKNOWLEDGED");
  if (item.state !== "Resolved") actionMarkup += `<div class="dialog-actions">${hasAcknowledgement ? "" : `<button class="outline-action" data-event="ACKNOWLEDGED" data-incident="${safe(item.id)}" type="button">Acknowledge receipt</button>`}${item.assignment?.state === "RESOLUTION_REQUESTED" ? `<button class="approve-button" data-event="RESOLVED" data-incident="${safe(item.id)}" type="button">Confirm resolution</button>` : ""}</div>`;
  $("#dialog-content").innerHTML = `<div class="dialog-kicker">SOS REQUEST · ${safe(item.displayId)}</div><h2 class="dialog-title">${safe(item.categoryLabel)}</h2><span class="status-pill ${item.state === "Assigned" ? "assigned" : item.state === "Resolved" ? "approved" : "pending"}"><i></i>${safe(item.state)}</span><p class="dialog-copy">${safe(item.detail)}</p><p class="dialog-copy">Synchronized ${safe(item.received)}${item.assignmentAgent ? ` · Assigned to ${safe(item.assignmentAgent)}` : ""}${item.assignment?.priority ? ` · Priority ${safe(item.assignment.priority)}` : ""}</p><h3 class="event-heading">Recorded progress</h3>${eventList}${actionMarkup}`;
  $("#detail-dialog").showModal();
}
function openApplicant(id) {
  const item = applicants.find((application) => application.backendId === id); if (!item) return;
  $("#dialog-content").innerHTML = `<div class="dialog-kicker">RESCUE AGENT APPLICATION</div><h2 class="dialog-title">${safe(item.id)}</h2><span class="status-pill pending"><i></i>Pending review</span><p class="dialog-copy">This account requested rescue-agent access. Verify the applicant through your organization's process before approving access. The portal stores no applicant name or contact information.</p><div class="dialog-actions"><button class="approve-button" data-decision="approve" data-applicant="${safe(item.backendId)}" type="button">Approve access</button><button class="reject-button" data-decision="reject" data-applicant="${safe(item.backendId)}" type="button">Decline</button></div>`;
  $("#detail-dialog").showModal();
}
async function decideApplicant(id, decision) {
  const approval = decision === "approve" ? "APPROVED" : "REJECTED";
  await request(`/v1/admin/agents/${encodeURIComponent(id)}/approval`, { method: "PUT", body: { approval } });
  $("#detail-dialog").close(); await refreshData(); toast(`Rescue-agent access ${decision === "approve" ? "approved" : "declined"}.`);
}
async function updateAgentStatus(id, approval) {
  await request(`/v1/admin/agents/${encodeURIComponent(id)}/approval`, { method: "PUT", body: { approval } });
  await refreshData();
  toast(approval === "SUSPENDED" ? "Responder access suspended." : "Account returned to pending review.");
}
async function assignIncident(form) {
  const values = new FormData(form); const id = String(values.get("incidentId"));
  await request(`/v1/admin/incidents/${encodeURIComponent(id)}/assign`, { method: "POST", body: { agentId: values.get("agentId"), priority: values.get("priority") } });
  $("#detail-dialog").close(); await refreshData(); toast("Responder assigned.");
}
async function coordinatorEvent(id, eventName) {
  await request(`/v1/admin/incidents/${encodeURIComponent(id)}/events`, { method: "POST", body: { event: eventName } });
  $("#detail-dialog").close(); await refreshData(); toast(eventName === "RESOLVED" ? "Request marked resolved." : "Receipt acknowledged.");
}
function addResource() {
  $("#dialog-content").innerHTML = `<div class="dialog-kicker">COORDINATOR RESOURCE</div><h2 class="dialog-title">Add a resource listing</h2><p class="dialog-copy">Use a supply description only. Avoid names, contact details and location information.</p><form id="resource-form" class="resource-form"><label>Description<input name="description" required maxlength="280" placeholder="Bottled drinking water"></label><label>Category<select name="category"><option value="DRINKING_WATER">Drinking water</option><option value="FOOD">Food</option><option value="MEDICAL_SUPPLIES">Medical supplies</option><option value="SHELTER">Shelter</option><option value="CHARGING">Charging</option><option value="OTHER">Other</option></select></label><label>Quantity (optional)<input name="quantity" type="number" min="0" max="1000000" placeholder="Leave blank if unknown"></label><label>Availability<select name="available"><option value="true">Available</option><option value="false">Unavailable</option></select></label><div class="dialog-actions"><button class="approve-button" type="submit">Publish listing</button><button class="reject-button" id="cancel-resource" type="button">Cancel</button></div></form>`;
  $("#detail-dialog").showModal();
}

$("#login-form").addEventListener("submit", signIn);
document.addEventListener("click", async (event) => {
  const nav = event.target.closest("[data-view]"); if (nav) return showView(nav.dataset.view);
  const open = event.target.closest("[data-open]"); if (open) return showView(open.dataset.open);
  if (event.target.closest("#logout") || event.target.closest("[data-logout]")) return signOut();
  if (event.target.closest("#dialog-close") || event.target.closest("#cancel-resource")) return $("#detail-dialog").close();
  const decision = event.target.closest("[data-decision]"); if (decision) { decision.disabled = true; try { await decideApplicant(decision.dataset.applicant, decision.dataset.decision); } catch (error) { toast(error.message); decision.disabled = false; } return; }
  const agentStatus = event.target.closest("[data-agent-status]"); if (agentStatus) { agentStatus.disabled = true; try { await updateAgentStatus(agentStatus.dataset.agent, agentStatus.dataset.agentStatus); } catch (error) { toast(error.message); agentStatus.disabled = false; } return; }
  const requestRow = event.target.closest("[data-request]"); if (requestRow) return openRequest(requestRow.dataset.request);
  const serverEvent = event.target.closest("[data-event]"); if (serverEvent) { serverEvent.disabled = true; try { await coordinatorEvent(serverEvent.dataset.incident, serverEvent.dataset.event); } catch (error) { toast(error.message); serverEvent.disabled = false; } return; }
  if (event.target.closest("#refresh-data") || event.target.closest("#refresh-overview")) { try { await refreshData(true); } catch (error) { toast(error.message); } return; }
  if (event.target.closest("#add-resource")) return addResource();
});
document.addEventListener("submit", async (event) => {
  if (event.target.id === "assign-form") { event.preventDefault(); const submit = event.submitter; if (submit) submit.disabled = true; try { await assignIncident(event.target); } catch (error) { toast(error.message); if (submit) submit.disabled = false; } }
  if (event.target.id === "resource-form") {
    event.preventDefault(); const form = event.target; const submit = event.submitter; const values = new FormData(form);
    const quantityText = String(values.get("quantity")).trim(); const quantity = quantityText ? Number(quantityText) : null;
    if (quantity !== null && (!Number.isInteger(quantity) || quantity < 0 || quantity > 1_000_000)) { toast("Enter a whole quantity from 0 to 1,000,000."); return; }
    if (submit) submit.disabled = true;
    try {
      await request("/v1/admin/resources", { method: "POST", body: { description: String(values.get("description")).trim(), category: values.get("category"), available: values.get("available") === "true", quantity } });
      $("#detail-dialog").close(); await refreshData(); toast("Resource listing published.");
    } catch (error) { toast(error.message); if (submit) submit.disabled = false; }
  }
});
$("#request-search").addEventListener("input", renderRequests);
$("#request-filters").addEventListener("click", (event) => { const button = event.target.closest("[data-filter]"); if (!button) return; activeFilter = button.dataset.filter; $$(".filter-tab").forEach((tab) => tab.classList.toggle("selected", tab === button)); renderRequests(); });
$("#detail-dialog").addEventListener("click", (event) => { if (event.target === event.currentTarget) event.currentTarget.close(); });
document.addEventListener("keydown", (event) => { const row = event.target.closest?.("[data-request]"); if (row && (event.key === "Enter" || event.key === " ")) { event.preventDefault(); openRequest(row.dataset.request); } });

const requestedView = location.hash.slice(1);
if (["overview", "requests", "responders", "resources"].includes(requestedView)) showView(requestedView);
