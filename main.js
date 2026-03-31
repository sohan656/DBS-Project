const API = '/api';

//  Clock 
function updateClock() {
  const now = new Date();
  document.getElementById('clock').textContent = now.toLocaleTimeString('en-US', { hour12: false });
}
setInterval(updateClock, 1000);
updateClock();

//  Navigation 
function navigate(page) {
  document.querySelectorAll('.page').forEach(p => p.classList.remove('active'));
  document.querySelectorAll('.nav-item').forEach(n => n.classList.remove('active'));
  document.getElementById('page-' + page).classList.add('active');
  document.querySelector(`[data-page="${page}"]`).classList.add('active');

  if (page === 'dashboard')       { loadStats(); setTimeout(loadHeatmap, 100); loadCharts(); }
  if (page === 'victims')         searchVictims();
  if (page === 'cases')           searchCases();
  if (page === 'reports')         searchReports();
  if (page === 'classifications') searchClassifications();
}

//  Helpers 
function statusBadge(s) {
  if (!s) return '<span class="badge badge-dim">—</span>';
  const map = { IC: 'badge-blue', AA: 'badge-yellow', AO: 'badge-green', JA: 'badge-green', JO: 'badge-red' };
  return `<span class="badge ${map[s] || 'badge-dim'}">${s}</span>`;
}

function sexLabel(s) {
  if (s === 'M') return 'Male';
  if (s === 'F') return 'Female';
  if (s === 'X') return 'Non-binary';
  return s || '—';
}

function emptyRow(cols, msg = 'No records found') {
  return `<tr><td colspan="${cols}">
    <div class="empty-state">
      <div class="empty-icon">◎</div>
      <div class="empty-text">${msg}</div>
    </div>
  </td></tr>`;
}

function loadingRow(cols) {
  return `<tr><td colspan="${cols}"><div class="loader">SEARCHING...</div></td></tr>`;
}

function setError(id, msg) {
  document.getElementById(id).innerHTML = msg
    ? `<div class="error-box">⚠ ${msg}</div>`
    : '';
}

//  Stats (Dashboard) 
async function loadStats() {
  try {
    const res = await fetch(`${API}/stats`);
    const d = await res.json();

    document.getElementById('stat-victims').textContent = d.total_victims.toLocaleString();
    document.getElementById('stat-cases').textContent   = d.total_cases.toLocaleString();
    document.getElementById('stat-reports').textContent = d.total_reports.toLocaleString();

    // Status breakdown
    const sl = document.getElementById('status-list');
    sl.innerHTML = '';
    d.status_breakdown.forEach(row => {
      const div = document.createElement('div');
      div.style.cssText = 'display:flex;justify-content:space-between;align-items:center;padding:6px 0;border-bottom:1px solid var(--border)';
      div.innerHTML = `
        <span style="font-size:.85rem">${statusBadge(row.status)}</span>
        <span style="font-family:var(--mono);font-size:.75rem;color:var(--text-dim)">${row.count.toLocaleString()}</span>`;
      sl.appendChild(div);
    });

    // Top crimes bar chart
    const tc = document.getElementById('top-crimes');
    tc.innerHTML = '';
    const max = d.top_crimes[0]?.count || 1;
    d.top_crimes.forEach(row => {
      const pct = (row.count / max * 100).toFixed(1);
      tc.innerHTML += `
        <div class="bar-item">
          <div class="bar-label" title="${row.description}">${row.description}</div>
          <div class="bar-track"><div class="bar-fill" style="width:${pct}%"></div></div>
          <div class="bar-count">${row.count}</div>
        </div>`;
    });
  } catch (e) {
    console.error('Stats error:', e);
  }
}

//  Victims 
async function searchVictims() {
  const q     = document.getElementById('victim-search').value.trim();
  const tbody = document.getElementById('victim-tbody');
  tbody.innerHTML = loadingRow(5);
  setError('victim-error', '');

  try {
    const res  = await fetch(`${API}/victims?search=${encodeURIComponent(q)}`);
    const data = await res.json();

    if (!data.length) { tbody.innerHTML = emptyRow(5); return; }

    tbody.innerHTML = data.map(v => `
      <tr onclick="openVictim(${v.victim_id})">
        <td class="mono" style="color:var(--accent)">#${v.victim_id}</td>
        <td>${v.age ?? '—'}</td>
        <td>${sexLabel(v.sex)}</td>
        <td>${v.descent || '—'}</td>
        <td><button class="btn btn-ghost btn-sm" onclick="event.stopPropagation();openVictim(${v.victim_id})">VIEW →</button></td>
      </tr>`).join('');
  } catch (e) {
    setError('victim-error', `Connection error: ${e.message}`);
    tbody.innerHTML = `<tr><td colspan="5"></td></tr>`;
  }
}

async function openVictim(id) {
  openPanel('VICTIM RECORD', `ID · ${id}`);
  try {
    const res = await fetch(`${API}/victims/${id}`);
    const v   = await res.json();

    if (v.error) {
      document.getElementById('panel-body').innerHTML = `<div class="error-box">⚠ ${v.error}</div>`;
      return;
    }

    let html = `
      <div class="field-grid">
        <div class="field">
          <div class="field-label">Victim ID</div>
          <div class="field-value mono" style="color:var(--accent)">#${v.victim_id}</div>
        </div>
        <div class="field">
          <div class="field-label">Age</div>
          <div class="field-value">${v.age ?? '—'}</div>
        </div>
        <div class="field">
          <div class="field-label">Sex</div>
          <div class="field-value">${sexLabel(v.sex)}</div>
        </div>
        <div class="field">
          <div class="field-label">Descent</div>
          <div class="field-value">${v.descent || '—'}</div>
        </div>
      </div>
      <div class="sub-section">
        <div class="sub-section-title">Associated Cases (${v.cases.length})</div>`;

    if (!v.cases.length) {
      html += '<div style="color:var(--text-dim);font-size:.82rem;font-style:italic">No cases on record</div>';
    } else {
      v.cases.forEach(c => {
        html += `
          <div class="mini-card" onclick="openCase(${c.case_id})" style="cursor:pointer">
            <div class="mini-card-id">#${c.case_id}</div>
            <div>
              <div style="font-weight:500;color:var(--text-bright)">${c.crime_description || 'Unknown'}</div>
              <div style="color:var(--text-dim);font-size:.75rem;margin-top:3px">
                Area ${c.area_code || '—'} · ${statusBadge(c.status)}
              </div>
            </div>
          </div>`;
      });
    }

    html += '</div>';
    document.getElementById('panel-body').innerHTML = html;
  } catch (e) {
    document.getElementById('panel-body').innerHTML = `<div class="error-box">⚠ ${e.message}</div>`;
  }
}

//  Cases 
async function searchCases() {
  const q     = document.getElementById('case-search').value.trim();
  const tbody = document.getElementById('case-tbody');
  tbody.innerHTML = loadingRow(6);
  setError('case-error', '');

  try {
    const params = new URLSearchParams({ search: q });
    const res    = await fetch(`${API}/cases?${params}`);
    const data   = await res.json();

    if (!data.length) { tbody.innerHTML = emptyRow(6); return; }

    tbody.innerHTML = data.map(c => `
      <tr onclick="openCase(${c.case_id})">
        <td class="mono" style="color:var(--accent)">#${c.case_id}</td>
        <td>${c.crime_description || '—'}</td>
        <td>${c.area_code || '—'}</td>
        <td>${statusBadge(c.status)}</td>
        <td style="color:var(--text-dim)">${c.motivation || '—'}</td>
        <td><button class="btn btn-ghost btn-sm" onclick="event.stopPropagation();openCase(${c.case_id})">VIEW →</button></td>
      </tr>`).join('');
  } catch (e) {
    setError('case-error', `Connection error: ${e.message}`);
    tbody.innerHTML = `<tr><td colspan="6"></td></tr>`;
  }
}

async function openCase(id) {
  openPanel('CASE FILE', `CASE · ${id}`);
  try {
    const res = await fetch(`${API}/cases/${id}`);
    const c   = await res.json();

    if (c.error) {
      document.getElementById('panel-body').innerHTML = `<div class="error-box">⚠ ${c.error}</div>`;
      return;
    }

    let html = `
      <div class="field-grid">
        <div class="field">
          <div class="field-label">Case ID</div>
          <div class="field-value mono" style="color:var(--accent)">#${c.case_id}</div>
        </div>
        <div class="field">
          <div class="field-label">Status</div>
          <div class="field-value">${statusBadge(c.status)}</div>
        </div>
        <div class="field">
          <div class="field-label">Area Code</div>
          <div class="field-value">${c.area_code || '—'}</div>
        </div>
        <div class="field">
          <div class="field-label">Time</div>
          <div class="field-value mono">${c.time || '—'}</div>
        </div>
        <div class="field full">
          <div class="field-label">Crime Description</div>
          <div class="field-value">${c.crime_description || '—'}</div>
        </div>
        <div class="field">
          <div class="field-label">Part</div>
          <div class="field-value">${c.part || '—'}</div>
        </div>
        <div class="field">
          <div class="field-label">Code</div>
          <div class="field-value mono">${c.code || '—'}</div>
        </div>
        <div class="field full">
          <div class="field-label">Motivation</div>
          <div class="field-value">${c.motivation || '—'}</div>
        </div>
        ${c.latitude && c.longitude
          ? `<div class="field full">
               <div class="field-label">Coordinates</div>
               <div class="field-value">
                 <span class="coord-pill">📍 ${c.latitude}, ${c.longitude}</span>
               </div>
             </div>`
          : ''}
      </div>`;

    // Victims sub-section
    html += `<div class="sub-section"><div class="sub-section-title">Victims (${c.victims.length})</div>`;
    c.victims.forEach(v => {
      html += `
        <div class="mini-card" onclick="openVictim(${v.victim_id})" style="cursor:pointer">
          <div class="mini-card-id">#${v.victim_id}</div>
          <div>
            <div style="color:var(--text-bright)">${sexLabel(v.sex)}, Age ${v.age ?? '—'}</div>
            <div style="color:var(--text-dim);font-size:.75rem">Descent: ${v.descent || '—'}</div>
          </div>
        </div>`;
    });
    if (!c.victims.length) {
      html += '<div style="color:var(--text-dim);font-size:.82rem;font-style:italic">No victims linked</div>';
    }
    html += '</div>';

    // Reports sub-section
    html += `<div class="sub-section"><div class="sub-section-title">Reports (${c.reports.length})</div>`;
    c.reports.forEach(r => {
      html += `
        <div class="mini-card">
          <div class="mini-card-id">#${r.report_id}</div>
          <div>
            <div style="color:var(--text-bright)">District: ${r.district || '—'}</div>
            <div style="color:var(--text-dim);font-size:.75rem">Filed: ${r.time || '—'}</div>
          </div>
        </div>`;
    });
    if (!c.reports.length) {
      html += '<div style="color:var(--text-dim);font-size:.82rem;font-style:italic">No reports filed</div>';
    }
    html += '</div>';

    document.getElementById('panel-body').innerHTML = html;
  } catch (e) {
    document.getElementById('panel-body').innerHTML = `<div class="error-box">⚠ ${e.message}</div>`;
  }
}

//  Reports 
async function searchReports() {
  const q     = document.getElementById('report-search').value.trim();
  const tbody = document.getElementById('report-tbody');
  tbody.innerHTML = loadingRow(6);
  setError('report-error', '');

  try {
    const res  = await fetch(`${API}/reports?search=${encodeURIComponent(q)}`);
    const data = await res.json();

    if (!data.length) { tbody.innerHTML = emptyRow(6); return; }

    tbody.innerHTML = data.map(r => `
      <tr onclick="openCase(${r.case_id})">
        <td class="mono" style="color:var(--accent)">#${r.report_id}</td>
        <td class="mono">#${r.case_id}</td>
        <td>${r.district || '—'}</td>
        <td class="mono" style="color:var(--text-dim)">${r.time || '—'}</td>
        <td>${r.crime_description || '—'}</td>
        <td><button class="btn btn-ghost btn-sm" onclick="event.stopPropagation();openCase(${r.case_id})">VIEW CASE →</button></td>
      </tr>`).join('');
  } catch (e) {
    setError('report-error', `Connection error: ${e.message}`);
    tbody.innerHTML = `<tr><td colspan="6"></td></tr>`;
  }
}

//  Classifications 
async function searchClassifications() {
  const q     = document.getElementById('class-search').value.trim();
  const tbody = document.getElementById('class-tbody');
  tbody.innerHTML = loadingRow(4);
  setError('class-error', '');

  try {
    const res  = await fetch(`${API}/classifications?search=${encodeURIComponent(q)}`);
    const data = await res.json();

    if (!data.length) { tbody.innerHTML = emptyRow(4); return; }

    tbody.innerHTML = data.map(cl => `
      <tr>
        <td class="mono" style="color:var(--accent)">${cl.class_id}</td>
        <td class="mono">${cl.code || '—'}</td>
        <td><span class="badge ${cl.part == '1' ? 'badge-red' : 'badge-blue'}">PART ${cl.part || '—'}</span></td>
        <td>${cl.description || '—'}</td>
      </tr>`).join('');
  } catch (e) {
    setError('class-error', `Connection error: ${e.message}`);
    tbody.innerHTML = `<tr><td colspan="4"></td></tr>`;
  }
}

//  Detail Panel 
function openPanel(title, id) {
  document.getElementById('panel-title').textContent = title;
  document.getElementById('panel-id').textContent    = id;
  document.getElementById('panel-body').innerHTML    = '<div class="loader">RETRIEVING DATA...</div>';
  document.getElementById('detail-overlay').classList.add('open');
}

function closeDetailPanel() {
  document.getElementById('detail-overlay').classList.remove('open');
}

function closePanel(e) {
  if (e.target === document.getElementById('detail-overlay')) closeDetailPanel();
}

//  Init 
loadStats();
loadCharts();
// Delay heatmap so the map div is fully rendered before Leaflet touches it
setTimeout(loadHeatmap, 300);

//  Crime Hotspot Heatmap 
let crimeMap    = null;
let heatLayer   = null;
let markerGroup = null;
let mapInitialised = false;

function initMap() {
  if (mapInitialised) return;

  // Clear the loading placeholder text so Leaflet gets a clean div
  const mapDiv = document.getElementById('crime-map');
  mapDiv.innerHTML = '';

  crimeMap = L.map('crime-map', {
    zoomControl: true,
    preferCanvas: true  
  });

  L.tileLayer('https://{s}.basemaps.cartocdn.com/light_all/{z}/{x}/{y}{r}.png', {
    attribution: '&copy; <a href="https://carto.com/">CARTO</a>',
    subdomains: 'abcd',
    maxZoom: 19
  }).addTo(crimeMap);

  markerGroup = L.layerGroup();

  mapInitialised = true;
}

async function loadHeatmap() {
  initMap();

  const countEl = document.getElementById('map-count');
  countEl.textContent = 'LOADING...';

  try {
    const res  = await fetch(`${API}/hotspots`);
    const data = await res.json();

    // Remove old layers
    if (heatLayer) { crimeMap.removeLayer(heatLayer); heatLayer = null; }
    if (crimeMap.hasLayer(markerGroup)) crimeMap.removeLayer(markerGroup);
    markerGroup.clearLayers();

    if (!data.length) {
      countEl.textContent = 'No locations with coordinates found';
      return;
    }

    countEl.textContent = `${data.length.toLocaleString()} crimes plotted`;

    //  Heatmap layer 
    const heatPoints = data.map(d => [d.latitude, d.longitude, 1]);

    // Dynamically scale radius based on current zoom so hotspots
    // stay tight at all zoom levels
    function getHeatRadius() {
      const z = crimeMap.getZoom();
      if (z <= 10) return 8;
      if (z <= 12) return 12;
      if (z <= 14) return 16;
      return 20;
    }

    heatLayer = L.heatLayer(heatPoints, {
      radius:   getHeatRadius(),
      blur:     8,
      maxZoom:  18,
      max:      1.0,
      minOpacity: 0.4,
      gradient: { 0.0: '#0000ff', 0.3: '#2ecc71', 0.6: '#f39c12', 0.85: '#e74c3c', 1.0: '#c0392b' }
    }).addTo(crimeMap);

    // Re-render heatmap with tighter radius as user zooms in
    crimeMap.on('zoom', () => {
      if (heatLayer) heatLayer.setOptions({ radius: getHeatRadius() });
    });

    //  Individual markers (visible on zoom-in) 
    const statusColors = {
      IC: '#1a8cff', AO: '#2ecc71',
      AA: '#f39c12', JA: '#f39c12', JO: '#e74c3c'
    };

    data.forEach(d => {
      const color = statusColors[d.status] || '#6b8099';
      const icon  = L.divIcon({
        className: '',
        html: `<div style="width:10px;height:10px;border-radius:50%;
                 background:${color};border:2px solid rgba(255,255,255,0.5);
                 box-shadow:0 0 8px ${color};"></div>`,
        iconSize:   [10, 10],
        iconAnchor: [5, 5]
      });

      L.marker([d.latitude, d.longitude], { icon })
        .bindPopup(`
          <div style="font-family:monospace;font-size:12px;min-width:190px;line-height:1.6">
            <div style="font-weight:bold;color:#e8a317;margin-bottom:4px">CASE #${d.case_id}</div>
            <div><b>Crime:</b> ${d.crime_description || '—'}</div>
            <div><b>Area:</b>  ${d.area_code || '—'}</div>
            <div><b>Status:</b>${d.status || '—'}</div>
            <div style="margin-top:5px;font-size:10px;color:#999">
              ${d.latitude.toFixed(5)}, ${d.longitude.toFixed(5)}
            </div>
          </div>`, { maxWidth: 230 })
        .addTo(markerGroup);
    });

    //  Fit map to all points 
    const bounds = L.latLngBounds(data.map(d => [d.latitude, d.longitude]));
    crimeMap.fitBounds(bounds, { padding: [40, 40], maxZoom: 13 });

    //  Show/hide markers based on zoom level 
    // Remove any previous listener to avoid stacking
    crimeMap.off('zoomend');
    crimeMap.on('zoomend', () => {
      if (crimeMap.getZoom() >= 13) {
        if (!crimeMap.hasLayer(markerGroup)) crimeMap.addLayer(markerGroup);
      } else {
        if (crimeMap.hasLayer(markerGroup)) crimeMap.removeLayer(markerGroup);
      }
    });

    // Trigger the size recalculation in case the div was hidden before
    crimeMap.invalidateSize();

  } catch (e) {
    countEl.textContent = `Error: ${e.message}`;
    console.error('Heatmap error:', e);
  }
}

//  Reset map zoom to fit all data points 
function resetMapZoom() {
  if (!crimeMap || !heatLayer) return;
  const bounds = heatLayer._latlngs
    ? L.latLngBounds(heatLayer._latlngs.map(p => [p[0], p[1]]))
    : null;
  if (bounds && bounds.isValid()) {
    crimeMap.fitBounds(bounds, { padding: [40, 40], maxZoom: 13 });
  } else {
    crimeMap.setZoom(10);
  }
}

//  Charts 
// Store chart instances so we can destroy & recreate on reload
let chartArea  = null;
let chartTrend = null;
let chartAge   = null;

// Shared Chart.js defaults to match dark theme
const chartDefaults = {
  color: '#6b8099',
  font: { family: "'Share Tech Mono', monospace", size: 11 }
};

function makeGridOpts() {
  return { color: 'rgba(226,229,234,1)', borderColor: 'rgba(226,229,234,0)' };
}
function makeTickOpts() {
  return { color: '#9ca3af', font: { family: "'DM Mono', monospace", size: 10 } };
}

async function loadCharts() {
  await Promise.all([loadAreaChart(), loadTrendChart(), loadAgeChart()]);
}

//  1. Crimes by Area (horizontal bar) 
async function loadAreaChart() {
  try {
    const res  = await fetch(`${API}/charts/crimes-by-area`);
    const data = await res.json();
    if (!data.length) return;

    const labels = data.map(d => `Area ${d.area_code}`);
    const values = data.map(d => d.total);

    // Generate a gradient of amber shades per bar
    const colors = values.map((_, i) => {
      const alpha = 0.85 - (i / values.length) * 0.45;
      return `rgba(79, 70, 229, ${alpha})`;
    });

    if (chartArea) chartArea.destroy();
    chartArea = new Chart(document.getElementById('chart-area'), {
      type: 'bar',
      data: {
        labels,
        datasets: [{
          label: 'Cases',
          data: values,
          backgroundColor: colors,
          borderColor: 'rgba(79,70,229,0.2)',
          borderWidth: 1,
          borderRadius: 3,
        }]
      },
      options: {
        indexAxis: 'y',
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
          tooltip: {
            backgroundColor: '#ffffff',
            borderColor: '#e2e5ea',
            borderWidth: 1,
            titleColor: '#4f46e5',
            bodyColor: '#374151',
            callbacks: {
              label: ctx => ` ${ctx.parsed.x.toLocaleString()} cases`
            }
          }
        },
        scales: {
          x: { grid: makeGridOpts(), ticks: makeTickOpts() },
          y: { grid: makeGridOpts(), ticks: { ...makeTickOpts(), font: { size: 10 } } }
        }
      }
    });
  } catch(e) { console.error('Area chart error:', e); }
}

//  2. Crime Trend over Time (line chart) 
async function loadTrendChart() {
  try {
    const res  = await fetch(`${API}/charts/crime-trend`);
    const data = await res.json();
    if (!data.length) return;

    const labels = data.map(d => d.month);
    const values = data.map(d => d.total);

    if (chartTrend) chartTrend.destroy();
    chartTrend = new Chart(document.getElementById('chart-trend'), {
      type: 'line',
      data: {
        labels,
        datasets: [{
          label: 'Crimes',
          data: values,
          borderColor: '#4f46e5',
          backgroundColor: 'rgba(79,70,229,0.06)',
          borderWidth: 2,
          pointRadius: 2,
          pointHoverRadius: 5,
          pointBackgroundColor: '#4f46e5',
          fill: true,
          tension: 0.4,
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
          tooltip: {
            backgroundColor: '#ffffff',
            borderColor: '#e2e5ea',
            borderWidth: 1,
            titleColor: '#0ea5e9',
            bodyColor: '#374151',
            callbacks: {
              label: ctx => ` ${ctx.parsed.y.toLocaleString()} crimes`
            }
          }
        },
        scales: {
          x: {
            grid: makeGridOpts(),
            ticks: {
              ...makeTickOpts(),
              maxTicksLimit: 12,
              maxRotation: 45
            }
          },
          y: { grid: makeGridOpts(), ticks: makeTickOpts() }
        }
      }
    });
  } catch(e) { console.error('Trend chart error:', e); }
}

//  3. Victim Age Distribution (histogram bar) 
async function loadAgeChart() {
  try {
    const res  = await fetch(`${API}/charts/victim-age`);
    const data = await res.json();
    if (!data.length) return;

    const labels = data.map(d => d.age_group);
    const values = data.map(d => d.total);

    // Color bars from green (young) to red (old) for visual variety
    const palette = [
      '#2ecc71','#27ae60','#1a8cff','#2980b9',
      '#f39c12','#e67e22','#e74c3c','#c0392b','#922b21'
    ];

    if (chartAge) chartAge.destroy();
    chartAge = new Chart(document.getElementById('chart-age'), {
      type: 'bar',
      data: {
        labels,
        datasets: [{
          label: 'Victims',
          data: values,
          backgroundColor: labels.map((_, i) => palette[i % palette.length] + 'cc'),
          borderColor:     labels.map((_, i) => palette[i % palette.length]),
          borderWidth: 1,
          borderRadius: 4,
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
          tooltip: {
            backgroundColor: '#ffffff',
            borderColor: '#e2e5ea',
            borderWidth: 1,
            titleColor: '#111827',
            bodyColor: '#374151',
            callbacks: {
              label: ctx => ` ${ctx.parsed.y.toLocaleString()} victims`
            }
          }
        },
        scales: {
          x: { grid: makeGridOpts(), ticks: makeTickOpts() },
          y: { grid: makeGridOpts(), ticks: makeTickOpts() }
        }
      }
    });
  } catch(e) { console.error('Age chart error:', e); }
}

//  Add Record Modal 

function openAddModal(tab) {
  document.getElementById('add-modal').classList.add('open');
  switchAddTab(tab);
  document.getElementById('add-feedback').innerHTML = '';
}

function closeAddModal(e) {
  if (e.target === document.getElementById('add-modal'))
    document.getElementById('add-modal').classList.remove('open');
}

function switchAddTab(tab) {
  // Update tab buttons
  document.querySelectorAll('.add-tab').forEach(t => {
    t.classList.toggle('active', t.dataset.tab === tab);
  });
  // Show correct form
  ['victim', 'case', 'report'].forEach(t => {
    document.getElementById(`tab-${t}`).style.display = t === tab ? 'block' : 'none';
  });
  // Update subtitle
  const labels = { victim: 'VICTIM RECORD', case: 'CASE FILE', report: 'INCIDENT REPORT' };
  document.getElementById('add-modal-subtitle').textContent = labels[tab];
  document.getElementById('add-feedback').innerHTML = '';
}

function showFeedback(success, message) {
  const cls = success ? 'success-box' : 'error-box';
  const icon = success ? '✓' : '⚠';
  document.getElementById('add-feedback').innerHTML =
    `<div class="${cls}">${icon} ${message}</div>`;
}

function clearForm(prefix, fields) {
  fields.forEach(f => {
    const el = document.getElementById(`${prefix}-${f}`);
    if (el) el.value = '';
  });
}

//  Submit Victim 
async function submitVictim() {
  const payload = {
    victim_id: document.getElementById('v-victim_id').value.trim(),
    age:       document.getElementById('v-age').value.trim(),
    sex:       document.getElementById('v-sex').value,
    descent:   document.getElementById('v-descent').value,
  };

  if (!payload.victim_id || !payload.age || !payload.sex || !payload.descent) {
    showFeedback(false, 'All fields marked * are required.'); return;
  }

  try {
    const res  = await fetch(`${API}/victims`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
    const data = await res.json();
    if (data.error) { showFeedback(false, data.error); return; }
    showFeedback(true, `Victim #${data.victim_id} added successfully.`);
    clearForm('v', ['victim_id', 'age', 'sex', 'descent']);
    searchVictims(); // refresh table
  } catch(e) {
    showFeedback(false, `Connection error: ${e.message}`);
  }
}

//  Submit Case 
async function submitCase() {
  const payload = {
    case_id:    document.getElementById('c-case_id').value.trim(),
    area_code:  document.getElementById('c-area_code').value.trim(),
    status:     document.getElementById('c-status').value,
    time:       document.getElementById('c-time').value.trim(),
    motivation: document.getElementById('c-motivation').value.trim(),
    latitude:   document.getElementById('c-latitude').value.trim(),
    longitude:  document.getElementById('c-longitude').value.trim(),
    class_id:   document.getElementById('c-class_id').value.trim(),
    victim_id:  document.getElementById('c-victim_id').value.trim(),
  };

  if (!payload.case_id || !payload.area_code || !payload.status) {
    showFeedback(false, 'Case ID, Area Code and Status are required.'); return;
  }

  try {
    const res  = await fetch(`${API}/cases`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
    const data = await res.json();
    if (data.error) { showFeedback(false, data.error); return; }
    showFeedback(true, `Case #${data.case_id} added successfully.`);
    clearForm('c', ['case_id','area_code','status','time','motivation','latitude','longitude','class_id','victim_id']);
    searchCases(); // refresh table
  } catch(e) {
    showFeedback(false, `Connection error: ${e.message}`);
  }
}

//  Submit Report 
async function submitReport() {
  const payload = {
    report_id: document.getElementById('r-report_id').value.trim(),
    case_id:   document.getElementById('r-case_id').value.trim(),
    district:  document.getElementById('r-district').value.trim(),
    time:      document.getElementById('r-time').value.trim(),
  };

  if (!payload.report_id || !payload.case_id || !payload.district) {
    showFeedback(false, 'Report ID, Case ID and District are required.'); return;
  }

  try {
    const res  = await fetch(`${API}/reports`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
    const data = await res.json();
    if (data.error) { showFeedback(false, data.error); return; }
    showFeedback(true, `Report #${data.report_id} added successfully.`);
    clearForm('r', ['report_id','case_id','district','time']);
    searchReports(); // refresh table
  } catch(e) {
    showFeedback(false, `Connection error: ${e.message}`);
  }
}

//  Auth 

function openLoginModal() {
  document.getElementById('login-modal').classList.add('open');
  document.getElementById('login-username').focus();
  document.getElementById('login-error').style.display = 'none';
}

function closeLoginModal(e) {
  if (e.target === document.getElementById('login-modal'))
    document.getElementById('login-modal').classList.remove('open');
}

async function submitLogin() {
  const username = document.getElementById('login-username').value.trim();
  const password = document.getElementById('login-password').value;
  const errEl    = document.getElementById('login-error');

  if (!username || !password) {
    errEl.textContent    = '⚠ Please enter username and password';
    errEl.style.display  = 'block';
    return;
  }

  try {
    const res  = await fetch(`${API}/auth/login`, {
      method:      'POST',
      headers:     { 'Content-Type': 'application/json' },
      credentials: 'include',
      body:        JSON.stringify({ username, password })
    });
    const data = await res.json();

    if (data.error) {
      errEl.textContent   = `⚠ ${data.error}`;
      errEl.style.display = 'block';
      return;
    }

    document.getElementById('login-modal').classList.remove('open');
    document.getElementById('login-password').value = '';
    document.getElementById('login-username').value = '';
    applyAuthState(data.username, data.role);
  } catch(e) {
    errEl.textContent   = `⚠ Connection error: ${e.message}`;
    errEl.style.display = 'block';
  }
}

async function submitLogout() {
  await fetch(`${API}/auth/logout`, { method: 'POST', credentials: 'include' });
  applyAuthState(null, null);
}

function applyAuthState(username, role) {
  const isAdmin  = role === 'admin';
  const label    = document.getElementById('auth-label');
  const btn      = document.getElementById('auth-btn');
  const adminEls = document.querySelectorAll('.admin-only');

  if (username) {
    label.textContent = username.toUpperCase();
    label.style.color = isAdmin ? 'var(--accent)' : 'var(--green)';
    btn.textContent   = 'LOGOUT';
    btn.onclick       = submitLogout;
  } else {
    label.textContent = 'NOT LOGGED IN';
    label.style.color = 'var(--text-dim)';
    btn.textContent   = 'LOGIN';
    btn.onclick       = openLoginModal;
  }

  // Show/hide add buttons based on admin status
  adminEls.forEach(el => {
    el.classList.toggle('visible', isAdmin);
  });

  // If add modal is open and user just logged out, close it
  if (!isAdmin) {
    document.getElementById('add-modal').classList.remove('open');
  }
}

// Check session on page load
async function checkAuthState() {
  try {
    const res  = await fetch(`${API}/auth/me`, { credentials: 'include' });
    const data = await res.json();
    if (data.logged_in) applyAuthState(data.username, data.role);
  } catch(e) { /* not critical */ }
}

// Also guard the submitVictim/Case/Report against non-admin calls
const _origSubmitVictim = submitVictim;
const _origSubmitCase   = submitCase;
const _origSubmitReport = submitReport;

// Intercept add modal open — redirect to login if not admin
const _origOpenAddModal = openAddModal;
window.openAddModal = function(tab) {
  // check live session
  fetch(`${API}/auth/me`, { credentials: 'include' })
    .then(r => r.json())
    .then(data => {
      if (!data.logged_in || data.role !== 'admin') {
        openLoginModal();
        showToast('Please log in as admin to add records.');
      } else {
        _origOpenAddModal(tab);
      }
    });
};

function showToast(msg) {
  let toast = document.getElementById('toast');
  if (!toast) {
    toast = document.createElement('div');
    toast.id = 'toast';
    toast.style.cssText = `
      position:fixed;bottom:2rem;left:50%;transform:translateX(-50%);
      background:var(--surface2);border:1px solid var(--border2);
      color:var(--text);font-family:var(--mono);font-size:.8rem;
      padding:.65rem 1.25rem;border-radius:6px;z-index:9999;
      box-shadow:0 4px 20px rgba(0,0,0,0.5);
      animation:fadeUp .2s ease;
    `;
    document.body.appendChild(toast);
  }
  toast.textContent = msg;
  toast.style.display = 'block';
  setTimeout(() => { toast.style.display = 'none'; }, 3000);
}

// Run on load
checkAuthState();
