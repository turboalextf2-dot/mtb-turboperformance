const API = "/api/activos";
const list = document.querySelector("#asset-list");
const searchInput = document.querySelector("#search-input");
const emptyState = document.querySelector("#empty-state");
const loadingState = document.querySelector("#loading-state");
const form = document.querySelector("#asset-form");
const assetDialog = document.querySelector("#asset-dialog");
const scanDialog = document.querySelector("#scan-dialog");
const toast = document.querySelector("#toast");
let assets = [];
let activeFilter = "Todos";
let pendingDeleteId = null;
let toastTimer;
let cameraStream = null;
let scanTimer = null;
let barcodeDetector = null;

const esc = (value = "") => String(value).replace(/[&<>"']/g, (char) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[char]));

async function api(path = "", options = {}) {
  const response = await fetch(`${API}${path}`, {
    ...options,
    headers: { "Content-Type": "application/json", ...(options.headers || {}) },
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.error || "No se pudo completar la solicitud.");
  return data;
}

function showToast(message, type = "success") {
  toast.textContent = message;
  toast.className = `toast show ${type}`;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toast.classList.remove("show"), 3000);
}

function updateStats() {
  document.querySelector("#stat-total").textContent = assets.length;
  document.querySelector("#stat-operational").textContent = assets.filter((asset) => asset.estado === "Operativo").length;
  document.querySelector("#stat-repair").textContent = assets.filter((asset) => asset.estado === "En reparación").length;
  document.querySelector("#count-all").textContent = assets.length;
}

function assetIcon(type) {
  const icons = { Monitor: "▣", CPU: "▦", Laptop: "▱", Teclado: "⌨", Mouse: "◉", Impresora: "▤" };
  return icons[type] || "▧";
}

function renderAssets() {
  const term = searchInput.value.trim().toLocaleLowerCase();
  const filtered = assets.filter((asset) => {
    const matchesText = [asset.nombre, asset.etiqueta, asset.numero_serie, asset.tipo, asset.ubicacion].some((value) => value.toLocaleLowerCase().includes(term));
    return matchesText && (activeFilter === "Todos" || asset.estado === activeFilter);
  });
  list.innerHTML = filtered.map((asset) => `
    <article class="asset-card">
      <div class="asset-type-icon">${assetIcon(asset.tipo)}</div>
      <div class="asset-main">
        <div class="asset-title-line"><h3>${esc(asset.nombre)}</h3><span class="status-pill ${asset.estado === "Operativo" ? "status-ok" : asset.estado === "Baja" ? "status-off" : "status-repair"}"><i></i>${esc(asset.estado)}</span></div>
        <div class="asset-meta"><span class="asset-tag">${esc(asset.etiqueta)}</span><span class="meta-separator">·</span><span>${esc(asset.tipo)}</span><span class="meta-separator">·</span><span>${esc(asset.ubicacion || "Sin ubicación")}</span></div>
        <div class="asset-serial">N.º de serie <strong>${esc(asset.numero_serie)}</strong></div>
      </div>
      <div class="asset-actions"><button class="action-button" data-edit="${asset.id}" aria-label="Editar ${esc(asset.nombre)}" title="Editar">✎</button><button class="action-button action-delete" data-delete="${asset.id}" aria-label="Eliminar ${esc(asset.nombre)}" title="Eliminar">⌫</button></div>
    </article>`).join("");
  emptyState.hidden = filtered.length !== 0;
  list.hidden = filtered.length === 0;
  loadingState.hidden = true;
  updateStats();
}

async function loadAssets() {
  loadingState.hidden = false;
  list.hidden = true;
  try {
    assets = await api();
    renderAssets();
  } catch (error) {
    loadingState.hidden = true;
    emptyState.hidden = false;
    emptyState.querySelector("h3").textContent = "No se pudo conectar";
    emptyState.querySelector("p").textContent = error.message;
    showToast("No hay conexión con el servicio.", "error");
  }
}

function openCreate() {
  form.reset();
  document.querySelector("#asset-id").value = "";
  document.querySelector("#dialog-title").textContent = "Nuevo activo";
  document.querySelector("#save-asset").innerHTML = 'Guardar activo <span>→</span>';
  document.querySelector("#form-error").hidden = true;
  assetDialog.showModal();
}

function openEdit(id) {
  const asset = assets.find((item) => item.id === Number(id));
  if (!asset) return;
  form.reset();
  document.querySelector("#asset-id").value = asset.id;
  for (const [key, value] of Object.entries(asset)) {
    const field = form.elements.namedItem(key);
    if (field) field.value = value;
  }
  document.querySelector("#dialog-title").textContent = "Editar activo";
  document.querySelector("#save-asset").innerHTML = 'Guardar cambios <span>→</span>';
  document.querySelector("#form-error").hidden = true;
  assetDialog.showModal();
}

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  const id = document.querySelector("#asset-id").value;
  const payload = Object.fromEntries(new FormData(form).entries());
  delete payload.id;
  const button = document.querySelector("#save-asset");
  button.disabled = true;
  try {
    await api(id ? `/${id}` : "", { method: id ? "PUT" : "POST", body: JSON.stringify(payload) });
    assetDialog.close();
    await loadAssets();
    showToast(id ? "Activo actualizado correctamente." : "Activo agregado correctamente.");
  } catch (error) {
    const errorBox = document.querySelector("#form-error");
    errorBox.textContent = error.message;
    errorBox.hidden = false;
  } finally {
    button.disabled = false;
  }
});

list.addEventListener("click", (event) => {
  const editButton = event.target.closest("[data-edit]");
  const deleteButton = event.target.closest("[data-delete]");
  if (editButton) openEdit(editButton.dataset.edit);
  if (deleteButton) {
    pendingDeleteId = deleteButton.dataset.delete;
    const asset = assets.find((item) => item.id === Number(pendingDeleteId));
    document.querySelector("#delete-copy").textContent = `${asset?.nombre || "Este activo"} · ${asset?.etiqueta || ""}. Esta acción no se puede deshacer.`;
    document.querySelector("#delete-dialog").showModal();
  }
});

document.querySelector("#confirm-delete").addEventListener("click", async () => {
  if (!pendingDeleteId) return;
  try {
    await api(`/${pendingDeleteId}`, { method: "DELETE" });
    document.querySelector("#delete-dialog").close();
    pendingDeleteId = null;
    await loadAssets();
    showToast("Activo eliminado.");
  } catch (error) {
    showToast(error.message, "error");
  }
});

document.querySelector("#add-asset").addEventListener("click", openCreate);
document.querySelector("#empty-add").addEventListener("click", openCreate);
searchInput.addEventListener("input", () => {
  document.querySelector("#clear-search").hidden = !searchInput.value;
  renderAssets();
});
document.querySelector("#clear-search").addEventListener("click", () => {
  searchInput.value = "";
  document.querySelector("#clear-search").hidden = true;
  searchInput.focus();
  renderAssets();
});
document.querySelectorAll(".filter-chip").forEach((chip) => chip.addEventListener("click", () => {
  document.querySelector(".filter-chip.active").classList.remove("active");
  chip.classList.add("active");
  activeFilter = chip.dataset.filter;
  renderAssets();
}));
document.querySelectorAll("[data-close]").forEach((button) => button.addEventListener("click", () => document.querySelector(`#${button.dataset.close}`).close()));

function stopCamera() {
  clearTimeout(scanTimer);
  if (cameraStream) cameraStream.getTracks().forEach((track) => track.stop());
  cameraStream = null;
  document.querySelector("#camera-video").srcObject = null;
  document.querySelector(".camera-frame").classList.remove("camera-active");
  document.querySelector("#camera-placeholder").hidden = false;
  document.querySelector("#start-camera").textContent = "Activar cámara";
}

function finishScan(value) {
  stopCamera();
  scanDialog.close();
  searchInput.value = value;
  document.querySelector("#clear-search").hidden = false;
  activeFilter = "Todos";
  document.querySelector(".filter-chip.active").classList.remove("active");
  document.querySelector('[data-filter="Todos"]').classList.add("active");
  renderAssets();
  if (!assets.some((asset) => [asset.etiqueta, asset.numero_serie].some((text) => text.toLocaleLowerCase() === value.toLocaleLowerCase()))) {
    showToast(`No se encontró el código “${value}”. Puedes registrarlo como activo nuevo.`, "error");
  } else {
    showToast("Activo encontrado.");
  }
}

async function scanFrame() {
  if (!cameraStream) return;
  try {
    const results = await barcodeDetector.detect(document.querySelector("#camera-video"));
    if (results.length) return finishScan(results[0].rawValue);
  } catch (_error) {
    document.querySelector("#scan-message").textContent = "No se pudo leer el código. Intenta acercar la cámara.";
  }
  scanTimer = setTimeout(scanFrame, 250);
}

document.querySelector("#scan-button").addEventListener("click", () => scanDialog.showModal());
document.querySelector("#start-camera").addEventListener("click", async () => {
  if (cameraStream) return stopCamera();
  if (!("BarcodeDetector" in window)) {
    document.querySelector("#scan-message").textContent = "Este navegador no incluye lector automático. Ingresa el código abajo o usa Chrome actualizado.";
    return;
  }
  try {
    barcodeDetector = new BarcodeDetector({ formats: ["qr_code", "code_128", "code_39", "ean_13", "ean_8", "upc_a", "upc_e", "codabar"] });
    cameraStream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: "environment" } }, audio: false });
    const video = document.querySelector("#camera-video");
    video.srcObject = cameraStream;
    await video.play();
    document.querySelector(".camera-frame").classList.add("camera-active");
    document.querySelector("#camera-placeholder").hidden = true;
    document.querySelector("#start-camera").textContent = "Detener cámara";
    document.querySelector("#scan-message").textContent = "Buscando código... manténlo dentro del marco.";
    scanFrame();
  } catch (error) {
    stopCamera();
    document.querySelector("#scan-message").textContent = error.name === "NotAllowedError" ? "Permite el acceso a la cámara en tu navegador para escanear." : "La cámara necesita HTTPS y permisos del navegador. Usa la búsqueda manual por ahora.";
  }
});
scanDialog.addEventListener("close", stopCamera);
document.querySelector("#manual-scan-form").addEventListener("submit", (event) => {
  event.preventDefault();
  const value = document.querySelector("#manual-scan-input").value.trim();
  if (!value) return;
  document.querySelector("#manual-scan-input").value = "";
  finishScan(value);
});
document.querySelector("#today-label").textContent = new Intl.DateTimeFormat("es-MX", { weekday: "short", day: "numeric", month: "short" }).format(new Date());

if ("serviceWorker" in navigator) navigator.serviceWorker.register("/static/service-worker.js").catch(() => {});
loadAssets();
