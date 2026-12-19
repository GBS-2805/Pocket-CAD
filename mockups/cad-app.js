(() => {
  'use strict';

  /* ---------- icons ---------- */
  const ICONS = {
    chev: [".........", ".........", "..#...#..", "...#.#...", "....#....", ".........", ".........", ".........", "........."],
    undo: ["...#.....", "..##.....", ".#######.", "..##....#", "...#....#", "........#", ".......#.", "...####..", "........."],
    redo: [".....#...", ".....##..", ".#######.", "#....##..", "#....#...", "#........", ".#.......", "..####...", "........."],
    point: [".........", ".........", "...###...", "..#####..", "..#####..", "..#####..", "...###...", ".........", "........."],
    edge: ["........#", ".......#.", "......#..", ".....#...", "....#....", "...#.....", "..#......", ".#.......", "#........"],
    face: ["#########", "#.#.#.#.#", "##.#.#.##", "#.#.#.#.#", "##.#.#.##", "#.#.#.#.#", "##.#.#.##", "#.#.#.#.#", "#########"],
    solid: ["....#....", "..##.##..", "##.....##", "#.##.##.#", "#...#...#", "#...#...#", "#...#...#", ".##.#.##.", "...###..."],
    all: ["###...###", "#.......#", "#.......#", ".........", "....#....", ".........", "#.......#", "#.......#", "###...###"],
    list: ["##.######", ".........", "##.######", ".........", ".##.#####", ".........", ".##.#####", ".........", "##.######"],
    plus: ["....#....", "....#....", "....#....", "....#....", "#########", "....#....", "....#....", "....#....", "....#...."],
    search: ["..####...", ".#....#..", "#......#.", "#......#.", "#......#.", ".#....#..", "..####...", "......##.", ".......##"],
    snap: ["##.....##", "##.....##", ".........", "##.....##", "##.....##", "##.....##", ".##...##.", "..#####..", "........."],
    eye: [".........", "..#####..", ".#.....#.", "#..###..#", "#..###..#", ".#.....#.", "..#####..", ".........", "........."],
    eyeoff: ["#........", ".######..", ".##....#.", "#..##...#", "#...##..#", ".#...##..", "..####.#.", "........#", "........."],
    lock: ["..#####..", ".#.....#.", ".#.....#.", "#########", "#.......#", "#...#...#", "#...#...#", "#.......#", "#########"],
    box: ["..#######", ".#.....##", "#######.#", "#.....#.#", "#.....#.#", "#.....#.#", "#.....#.#", "#.....##.", "#######.."],
    cyl: [".#######.", "#.......#", ".#######.", "#.......#", "#.......#", "#.......#", "#.......#", "#.......#", ".#######."],
    sphere: ["..#####..", ".##...##.", "#.#...#.#", "#.......#", "#########", "#.......#", "#.......#", ".#.....#.", "..#####.."],
    line: ["........#", ".......#.", "......#..", ".....#...", "....#....", "...#.....", "..#......", ".#.......", "#........"],
    circle: ["..#####..", ".#.....#.", "#.......#", "#.......#", "#...#...#", "#.......#", "#.......#", ".#.....#.", "..#####.."],
    rect: [".........", "#########", "#.......#", "#.......#", "#.......#", "#.......#", "#.......#", "#########", "........."],
    polygon: ["....#....", "..##.##..", ".#.....#.", "#.......#", "#.......#", ".#.....#.", "..#...#..", "..#####..", "........."],
    extrude: ["....#....", "...###...", "..#.#.#..", "....#....", "#########", "#.......#", "#.......#", "#.......#", "#########"],
    fillet: ["#####....", ".....##..", ".......#.", ".......#.", "........#", "........#", "........#", "........#", "........#"],
    measure: [".........", ".........", "#########", "#.#.#.#.#", "#.#...#.#", "#.......#", "#########", ".........", "........."],
    move: ["....#....", "...###...", "....#....", ".#..#..#.", "#########", ".#..#..#.", "....#....", "...###...", "....#...."],
    boolean: [".###.....", "#...#....", "#..####..", "#.##.#.#.", ".#.#.#..#", "..##.#..#", "...#...#.", "....###..", "........."],
    shell: ["#########", "#.......#", "#.#####.#", "#.#...#.#", "#.#...#.#", "#.#...#.#", "#.#####.#", "#.......#", "#########"],
    check: [".........", "........#", ".......#.", "......#..", "#....#...", ".#..#....", "..##.....", ".........", "........."],
    x: ["#.......#", ".#.....#.", "..#...#..", "...#.#...", "....#....", "...#.#...", "..#...#..", ".#.....#.", "#.......#"],
    minus: [".........", ".........", ".........", ".........", "#########", ".........", ".........", ".........", "........."],
    folder: [".........", "####.....", "#...#####", "#.......#", "#.......#", "#.......#", "#.......#", "#########", "........."],
    dots: [".........", ".........", ".........", ".........", "#...#...#", ".........", ".........", ".........", "........."],
    view: ["..#####..", ".#.....#.", "#...#...#", "#..###..#", "#..###..#", "#...#...#", ".#.....#.", "..#####..", "........."],
    file: ["#########", "#.......#", "#.......#", "#.......#", "#.......#", "#.......#", "#.......#", "#.......#", "#########"],
    save: ["#########", "#.......#", "#.#####.#", "#.#...#.#", "#.#...#.#", "#.#####.#", "#.......#", "#.......#", "#########"],
    export: ["....#....", "...###...", "..#.#.#..", "....#....", "#########", "#.......#", "#.......#", "#.......#", "#########"],
    share: ["....#....", "...###...", "..#.#.#..", "....#....", "#########", "#.......#", "#.......#", "#.......#", "#########"],
    gear: ["..#####..", ".#..#..#.", "#..###..#", "#.#...#.#", "#.#...#.#", "#.#...#.#", "#..###..#", ".#..#..#.", "..#####.."],
    text: ["...###...", "..#...#..", ".#.....#.", ".#.....#.", ".#######.", ".#.....#.", ".#.....#.", ".#.....#.", "........."],
    plane: [".........", "..#######", "..#.....#", ".#.....#.", ".#.....#.", "#.....#..", "#######..", ".........", "........."],
    arrow: ["....#....", "...###...", "..#.#.#..", "....#....", "....#....", ".........", "#########", "#.......#", "#########"],
    clock: ["..#####..", ".#.....#.", "#...#...#", "#...#...#", "#...###.#", "#.......#", "#.......#", ".#.....#.", "..#####.."],
    menu: [".........", ".........", "#########", ".........", "#########", ".........", "#########", ".........", "........."]
  };

  function icon(name, size = 18) {
    const rows = ICONS[name] || ICONS.dots;
    let circles = '';
    rows.forEach((row, y) => {
      for (let x = 0; x < row.length; x++) if (row[x] === '#') circles += `<circle cx="${x + .5}" cy="${y + .5}" r=".37"/>`;
    });
    return `<svg class="di" width="${size}" height="${size}" viewBox="0 0 9 9" fill="currentColor" aria-hidden="true">${circles}</svg>`;
  }

  /* ---------- helpers ---------- */
  const $ = (sel, root = document) => root.querySelector(sel);
  const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
  const clone = (o) => JSON.parse(JSON.stringify(o));
  const pad = (n) => String(n).padStart(2, '0');
  let CW = 390, CH = 844, CX = 195, CY = 330;
  const MONO = 'ui-monospace,SFMono-Regular,Menlo,monospace';
  const ACCENT = '#FF5A1F';
  const GROUPS = { create: '#8E7FA8', build: '#5F7F7A', modify: '#A9553B', finish: '#A98A45' };

  const DEFAULT_KEYS = {
    move: 'KeyG', extrude: 'KeyE', fillet: 'KeyB', rotate: 'KeyR', boolean: 'KeyQ',
    delete: 'KeyX', fit: 'KeyF', selectAll: 'KeyA', focus: 'Space'
  };
  const KEY_ACTIONS = [
    ['move', 'Move'], ['extrude', 'Extrude'], ['fillet', 'Fillet'], ['rotate', 'Rotate'],
    ['boolean', 'Boolean'], ['delete', 'Delete'], ['fit', 'Fit all'], ['selectAll', 'Select all'], ['focus', 'Focus selection']
  ];
  const KEYS_KEY = 'formia.keys.v1';

  function loadKeys() {
    try {
      const d = JSON.parse(localStorage.getItem(KEYS_KEY) || '{}');
      return { ...DEFAULT_KEYS, ...(d && typeof d === 'object' ? d : {}) };
    } catch (err) { return { ...DEFAULT_KEYS }; }
  }

  function saveKeys() {
    try { localStorage.setItem(KEYS_KEY, JSON.stringify(state.keys)); } catch (err) { /* storage blocked */ }
  }

  function keyLabel(code) {
    if (!code) return '—';
    if (code === 'Space') return 'Space';
    if (code.startsWith('Key')) return code.slice(3);
    if (code.startsWith('Digit')) return code.slice(5);
    if (code.startsWith('Numpad')) return `Num ${code.slice(6)}`;
    return { ArrowUp: '↑', ArrowDown: '↓', ArrowLeft: '←', ArrowRight: '→', Backspace: '⌫', Slash: '/', Period: '.', Comma: ',' }[code] || code.replace('Left', '').replace('Right', '');
  }

  const phone = $('#phone');
  const canvas = $('#view');
  const ctxMenu = $('#ctxMenu');
  const radialEl = $('#radial');
  const ctx = canvas.getContext('2d');
  const popover = $('#popover');
  const toastEl = $('#toast');
  const fileMeta = $('#fileMeta');
  const compassEl = $('#compass');
  const viewLabel = $('#viewLabel');
  const undoBtn = $('#undoBtn');
  const redoBtn = $('#redoBtn');
  const fileBtn = $('#fileBtn');
  const appBtn = $('#appBtn');
  const viewBtn = $('#viewBtn');
  const hudEl = $('#hud');
  const statusEl = $('#status');
  const actionsEl = $('#actions');
  const flyoutEl = $('#flyout');
  const paletteEl = $('#palette');
  const railEl = $('#rail');
  const tabsEl = $('#tabs');

  const dpr = Math.min(2, window.devicePixelRatio || 1);

  function defaultZoom() { return clamp(Math.min(CW, CH) / 420, 0.9, 1.75); }

  function sizeCanvas() {
    const r = phone.getBoundingClientRect();
    CW = Math.max(320, Math.round(r.width));
    CH = Math.max(400, Math.round(r.height));
    CX = CW / 2;
    CY = CH * 0.47;
    canvas.width = Math.round(CW * dpr);
    canvas.height = Math.round(CH * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    if (!state.zoomManual) state.zoom = defaultZoom();
    draw();
  }

  /* ---------- model ---------- */
  const initialParts = () => [
    { id: 'plate', name: 'Base plate', type: 'box', c: [0, 6, 0], s: [120, 12, 80] },
    { id: 'bossA', name: 'Boss A', type: 'cyl', c: [-42, 21, -26], r: 8, h: 18 },
    { id: 'bossB', name: 'Boss B', type: 'cyl', c: [42, 21, -26], r: 8, h: 18 },
    { id: 'bossC', name: 'Boss C', type: 'cyl', c: [-42, 21, 26], r: 8, h: 18 },
    { id: 'bossD', name: 'Boss D', type: 'cyl', c: [42, 21, 26], r: 8, h: 18 },
    { id: 'center', name: 'Center boss', type: 'cyl', c: [0, 29, 0], r: 24, h: 34 },
    { id: 'support', name: 'Support', type: 'box', c: [30, 37, -34], s: [40, 50, 12] }
  ];

  const state = {
    theme: 'paper',
    model: initialParts(),
    sel: [{ type: 'face', part: 'center', key: 'top' }],
    mode: 'face',
    cmd: null,
    panel: null,
    pop: null,
    add: false,
    more: false,
    query: '',
    view: 'ISO',
    yaw: -0.72,
    pitch: 0.42,
    zoom: 1,
    zoomManual: false,
    pan: [0, 0],
    ortho: false,
    xray: false,
    grid: true,
    roll: 0,
    wire: false,
    boxMode: false,
    boxSel: null,
    menu: null,
    radial: null,
    groups: [],
    nextGroup: 1,
    keys: loadKeys(),
    listening: null,
    pressTimer: 0,
    pressPoint: null,
    suppressTap: false,
    gridStep: 1,
    units: 'mm',
    plane: 'XY',
    snap: true,
    snap2d: false,
    snaps: { END: true, MID: true, CENTER: true, '1/4': true, FACE: false },
    measurements: [],
    history: [],
    future: [],
    rev: 4,
    nextId: 1,
    toast: '',
    handle: null,
    handles: [],
    handleDrag: null,
    gizmoDrag: null,
    panDrag: null,
    hover: null,
    hoverPt: null,
    edit: null,
    rename: null,
    rulerDrag: null,
    drag: null,
    pinch: null,
    pointers: new Map(),
    pinched: false,
    toastTimer: 0,
    focusSearch: false
  };

  const CMD = {
    extrude: { label: 'Extrude', need: 'face', fields: ['d', 'dir', 'bool'], more: ['taper', 'draft', 'sym'], active: 'd' },
    fillet: { label: 'Fillet', need: 'edge', fields: ['d', 'shape', 'tan'], more: ['tension'], active: 'd' },
    shell: { label: 'Shell', need: 'face', fields: ['d', 'dir', 'offset'], more: [], active: 'd' },
    move: { label: 'Move', need: 'solid', fields: ['d', 'axis', 'copy'], more: [], active: 'd' },
    rotate: { label: 'Rotate', need: 'solid', fields: ['a', 'axis'], more: [], active: 'a' },
    boolean: { label: 'Boolean', need: 'solid', fields: ['op', 'keep'], more: [], active: null },
    measure: { label: 'Measure', need: null, fields: ['a', 'b', 'dist'], more: [], active: null }
  };

  const FIELDS = {
    d: { label: 'Distance', unit: 'MM', kind: 'number', step: 1, min: -60, max: 80, px: 8, lab: 10 },
    dir: { label: 'Direction', kind: 'seg', options: ['NORMAL', 'REVERSE'] },
    bool: { label: 'Boolean', kind: 'seg', options: ['NEW', 'UNION', 'DIFF'] },
    shape: { label: 'Shape', kind: 'seg', options: ['CONIC', 'CHORD', 'G2', 'FULL'] },
    tan: { label: 'Tangent edges', kind: 'toggle' },
    tension: { label: 'Tension', unit: '', kind: 'number', step: .05, min: 0, max: 1, px: 120, lab: .25 },
    taper: { label: 'Taper', unit: 'DEG', kind: 'number', step: 1, min: -45, max: 45, px: 2, lab: 15 },
    draft: { label: 'Draft', unit: 'DEG', kind: 'number', step: 1, min: -45, max: 45, px: 2, lab: 15 },
    sym: { label: 'Symmetric', kind: 'toggle' },
    a: { label: 'Angle', unit: 'DEG', kind: 'number', step: 5, min: -360, max: 360, px: 2, lab: 15 },
    axis: { label: 'Axis', kind: 'seg', options: ['X', 'Y', 'Z'] },
    op: { label: 'Operation', kind: 'seg', options: ['UNION', 'DIFF', 'ISECT'] },
    keep: { label: 'Keep tools', kind: 'toggle' },
    offset: { label: 'Offset', unit: 'MM', kind: 'number', step: 1, min: -20, max: 20, px: 8, lab: 10 },
    copy: { label: 'Keep original', kind: 'toggle' }
  };

  const VIEWS = {
    ISO: { yaw: -0.72, pitch: 0.42 },
    TOP: { yaw: 0, pitch: 1.45 },
    FRONT: { yaw: 0, pitch: 0.05 },
    RIGHT: { yaw: -1.5708, pitch: 0.05 },
    BOTTOM: { yaw: 0, pitch: -1.45 },
    BACK: { yaw: Math.PI, pitch: 0.05 },
    LEFT: { yaw: Math.PI / 2, pitch: 0.05 }
  };

  const PALETTE = [
    ['Extrude', 'E', 'extrude'], ['Fillet', 'B', 'fillet'], ['Measure', '', 'measure'], ['Shell', '', 'shell'],
    ['Move', 'G', 'move'], ['Rotate', 'R', 'rotate'], ['Boolean', 'Q', 'boolean'], ['Duplicate', '⇧D', 'duplicate'],
    ['Delete', 'X', 'delete'], ['Box', '', 'box'], ['Cylinder', '', 'cylinder'], ['Sphere', '', 'na:Sphere'],
    ['Line', '', 'na:Line'], ['Circle', '', 'na:Circle'], ['Rectangle', '', 'na:Rectangle'],
    ['Orthographic', 'NUM 5', 'ortho'], ['X-ray', '', 'xray'], ['Wireframe', 'W', 'wire'], ['Fit all', '', 'fit']
  ];

  /* ---------- geometry ---------- */
  function boxFaces(part) {
    const [cx, cy, cz] = part.c, [sx, sy, sz] = part.s;
    const x0 = cx - sx / 2, x1 = cx + sx / 2;
    const y0 = cy - sy / 2, y1 = cy + sy / 2;
    const z0 = cz - sz / 2, z1 = cz + sz / 2;
    const fil = Math.max(0, Math.min(part.fillet || 0, sx / 2 - 1, sz / 2 - 1, sy / 2 - 1));
    const yt = y1 - fil;
    const tx = sx / 2 - fil, tz = sz / 2 - fil;
    const v = [
      [x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1],
      [x0, yt, z0], [x1, yt, z0], [x1, yt, z1], [x0, yt, z1]
    ];
    return [
      { part, key: 'top', pts: [[cx - tx, y1, cz - tz], [cx + tx, y1, cz - tz], [cx + tx, y1, cz + tz], [cx - tx, y1, cz + tz]], n: [0, 1, 0] },
      { part, key: 'bottom', pts: [v[0], v[3], v[2], v[1]], n: [0, -1, 0] },
      { part, key: 'front', pts: [v[3], v[2], v[6], v[7]], n: [0, 0, 1] },
      { part, key: 'back', pts: [v[0], v[1], v[5], v[4]], n: [0, 0, -1] },
      { part, key: 'right', pts: [v[1], v[2], v[6], v[5]], n: [1, 0, 0] },
      { part, key: 'left', pts: [v[0], v[3], v[7], v[4]], n: [-1, 0, 0] }
    ];
  }

  function cylFaces(part) {
    const [cx, cy, cz] = part.c, r = part.r, h = part.h;
    const y0 = cy - h / 2, y1 = cy + h / 2;
    const fil = Math.max(0, Math.min(part.fillet || 0, r - 2, h / 2 - 2));
    const ys = y1 - fil, rt = Math.max(1, r - fil);
    const N = 32, faces = [];
    for (let i = 0; i < N; i++) {
      const a0 = i / N * Math.PI * 2, a1 = (i + 1) / N * Math.PI * 2;
      const p0 = [cx + r * Math.cos(a0), y0, cz + r * Math.sin(a0)];
      const p1 = [cx + r * Math.cos(a1), y0, cz + r * Math.sin(a1)];
      const p2 = [cx + r * Math.cos(a1), ys, cz + r * Math.sin(a1)];
      const p3 = [cx + r * Math.cos(a0), ys, cz + r * Math.sin(a0)];
      const am = (a0 + a1) / 2;
      faces.push({ part, key: 'side', pts: [p0, p1, p2, p3], n: [Math.cos(am), 0, Math.sin(am)], side: true });
    }
    const top = [], bottom = [];
    for (let i = 0; i < N; i++) {
      const a = i / N * Math.PI * 2;
      top.push([cx + rt * Math.cos(a), y1, cz + rt * Math.sin(a)]);
      bottom.push([cx + r * Math.cos(a), y0, cz + r * Math.sin(a)]);
    }
    faces.push({ part, key: 'top', pts: top, n: [0, 1, 0], cap: true });
    faces.push({ part, key: 'bottom', pts: bottom, n: [0, -1, 0], cap: true });
    return faces;
  }

  function buildFaces() {
    const out = [];
    for (const part of state.model) {
      if (part.hidden) continue;
      out.push(...(part.type === 'box' ? boxFaces(part) : cylFaces(part)));
    }
    return out;
  }

  function project(p) {
    const cy = Math.cos(state.yaw), sy = Math.sin(state.yaw);
    const cp = Math.cos(state.pitch), sp = Math.sin(state.pitch);
    const x0 = p[0], y0 = p[1] - 31, z0 = p[2];
    const x1 = x0 * cy + z0 * sy;
    const z1 = -x0 * sy + z0 * cy;
    const y1 = y0 * cp - z1 * sp;
    const z2 = y0 * sp + z1 * cp;
    const D = 520;
    const s = state.ortho ? 2.2 * state.zoom : 2.2 * state.zoom * D / (D - z2);
    const sx = x1 * s, syy = -y1 * s, roll = state.roll || 0;
    const rx = sx * Math.cos(roll) - syy * Math.sin(roll);
    const ry = sx * Math.sin(roll) + syy * Math.cos(roll);
    return [CX + rx + state.pan[0], CY + ry + state.pan[1], z2];
  }

  function rotateVec(n) {
    const cy = Math.cos(state.yaw), sy = Math.sin(state.yaw);
    const cp = Math.cos(state.pitch), sp = Math.sin(state.pitch);
    const x1 = n[0] * cy + n[2] * sy;
    const z1 = -n[0] * sy + n[2] * cy;
    const y1 = n[1] * cp - z1 * sp;
    const z2 = n[1] * sp + z1 * cp;
    return [x1, y1, z2];
  }

  function faceCenter(face) {
    let x = 0, y = 0, z = 0;
    for (const p of face.pts) { x += p[0]; y += p[1]; z += p[2]; }
    return [x / face.pts.length, y / face.pts.length, z / face.pts.length];
  }

  function partById(id) { return state.model.find(p => p.id === id); }
  function selectedPart() { return state.sel.length ? partById(state.sel[0].part) : null; }
  function selectedFace() {
    const s = state.sel.find(x => x.type === 'face');
    if (!s) return null;
    return buildFaces().find(f => f.part.id === s.part && f.key === s.key) || null;
  }
  function isFaceSelected(face) {
    return state.sel.some(s => s.type === 'face' && s.part === face.part.id && s.key === face.key);
  }
  function isPartSelected(part) {
    return state.sel.some(s => (s.type === 'solid' || s.type === 'face' || s.type === 'edge') && s.part === part.id);
  }
  function isEdgeSelected(face) {
    return state.sel.some(s => s.type === 'edge' && s.part === face.part.id && s.key === face.key);
  }

  function faceName(face) {
    if (face.part.type === 'cyl') return face.key === 'top' ? 'Top face' : face.key === 'bottom' ? 'Bottom face' : 'Side face';
    return { top: 'Top face', bottom: 'Bottom face', front: 'Front face', back: 'Back face', left: 'Left face', right: 'Right face' }[face.key] || 'Face';
  }

  function dims(part) {
    if (part.type === 'box') return `${(part.s[0] / 10).toFixed(1)} × ${(part.s[2] / 10).toFixed(1)} × ${(part.s[1] / 10).toFixed(1)}`;
    return `Ø${(part.r * 2 / 10).toFixed(1)} × ${(part.h / 10).toFixed(1)}`;
  }

  /* ---------- selection summary ---------- */
  function selectionInfo() {
    if (!state.sel.length) return ['Nothing selected', 'TAP THE MODEL · DRAG TO ORBIT'];
    if (state.sel.length > 1) {
      const names = [...new Set(state.sel.map(s => partById(s.part)?.name).filter(Boolean))];
      return [`${state.sel.length} ${state.sel[0].type === 'face' ? 'faces' : state.sel[0].type === 'edge' ? 'edges' : 'solids'}`, names.join(', ').toUpperCase()];
    }
    const s = state.sel[0], p = partById(s.part);
    if (!p) return ['Nothing selected', 'TAP THE MODEL'];
    if (s.type === 'face') {
      const face = buildFaces().find(f => f.part.id === s.part && f.key === s.key);
      return [face ? faceName(face) : 'Face', p.name.toUpperCase()];
    }
    if (s.type === 'edge') return [s.key === 'top' && p.type === 'cyl' ? 'Top rim edge' : 'Edge', p.name.toUpperCase()];
    if (s.type === 'point') return ['Snap point', `${(s.q[0] / 10).toFixed(1)}, ${(s.q[1] / 10).toFixed(1)}, ${(s.q[2] / 10).toFixed(1)} MM`];
    return [p.name, `${p.type === 'box' ? 'BOX' : 'CYLINDER'} · ${dims(p)}`];
  }

  function suggestions() {
    const t = state.sel.length ? state.sel[0].type : 'none';
    if (t === 'face') return [['Extrude', 'extrude', 'extrude'], ['Shell', 'shell', 'shell'], ['Measure', 'measure', 'measure'], ['More', 'dots', 'more']];
    if (t === 'edge') return [['Fillet', 'fillet', 'fillet'], ['Chamfer', 'fillet', 'chamfer'], ['Measure', 'measure', 'measure'], ['More', 'dots', 'more']];
    if (t === 'solid') return [['Move', 'move', 'move'], ['Rotate', 'rotate', 'rotate'], ['Boolean', 'boolean', 'boolean'], ['Duplicate', 'duplicate', 'duplicate'], ['More', 'dots', 'more']];
    if (t === 'point') return [['Measure', 'measure', 'measure'], ['CPlane', 'plane', 'cplane'], ['More', 'dots', 'more']];
    return [['Box', 'box', 'box'], ['Cylinder', 'cyl', 'cylinder'], ['Sketch', 'line', 'sketch'], ['More', 'dots', 'more']];
  }

  /* ---------- command values ---------- */
  function cmdValue(k) {
    const c = state.cmd;
    if (!c) return 0;
    if (k === 'd') return c.d;
    if (k === 'a') return c.a;
    if (k === 'tension') return c.tension;
    if (k === 'taper') return c.taper;
    if (k === 'draft') return c.draft;
    if (k === 'offset') return c.offset;
    return c[k];
  }

  function setCmdValue(k, v) {
    const c = state.cmd;
    if (!c) return;
    if (k === 'd') c.d = v;
    else if (k === 'a') c.a = v;
    else if (k === 'tension') c.tension = v;
    else if (k === 'taper') c.taper = v;
    else if (k === 'draft') c.draft = v;
    else if (k === 'offset') c.offset = v;
    else c[k] = v;
  }

  function fmt(k, v) {
    if (k === 'tension') return (+v).toFixed(2);
    if (k === 'a' || k === 'taper' || k === 'draft') return String(Math.round(v));
    return (+v).toFixed(1);
  }

  function startCmd(id, over = {}) {
    if (id === 'chamfer') { id = 'fillet'; over = { d: -1.5 }; }
    const def = CMD[id];
    if (!def) return;
    if (state.cmd) {
      state.model = clone(state.cmd.base);
      state.measurements = clone(state.cmd.baseMeasurements);
      state.rev = state.cmd.baseRev;
      state.sel = clone(state.cmd.baseSel);
      state.groups = clone(state.cmd.baseGroups || state.groups);
      state.edit = null;
    }
    if (def.need && !state.sel.some(s => s.type === def.need)) {
      showToast(`${def.label.toUpperCase()} — SELECT ${def.need.toUpperCase()} FIRST`);
      return;
    }
    const base = clone(state.model);
    const baseSel = clone(state.sel);
    const baseMeasurements = clone(state.measurements);
    const c = {
      id,       base, baseSel, baseMeasurements, baseGroups: clone(state.groups), baseRev: state.rev,
      d: 12, a: 15, dir: 'NORMAL', bool: 'NEW', shape: 'CONIC', tan: true,
      tension: .5, taper: 0, draft: 0, sym: false, axis: 'X', op: 'UNION',
      keep: false, offset: 0, copy: false, active: def.active, points: [], more: false
    };
    if (id === 'fillet') c.d = 4;
    if (id === 'shell') c.d = 2;
    if (id === 'move') c.d = 10;
    if (id === 'rotate') c.a = 15;
    Object.assign(c, over);
    state.cmd = c;
    state.panel = null;
    state.pop = null;
    state.more = false;
    state.add = false;
    state.boxMode = false;
    if (id === 'measure') c.points = [];
    applyPreview();
    render();
  }

  function pushFace(part, key, value, dir) {
    const sign = dir === 'REVERSE' ? -1 : 1;
    const v = value * sign;
    if (part.type === 'box') {
      if (key === 'top' || key === 'bottom') {
        const s = key === 'top' ? 1 : -1;
        part.s[1] = Math.max(2, part.s[1] + v);
        part.c[1] += s * v / 2;
      } else if (key === 'front' || key === 'back') {
        const s = key === 'front' ? 1 : -1;
        part.s[2] = Math.max(2, part.s[2] + v);
        part.c[2] += s * v / 2;
      } else {
        const s = key === 'right' ? 1 : -1;
        part.s[0] = Math.max(2, part.s[0] + v);
        part.c[0] += s * v / 2;
      }
    } else {
      if (key === 'top' || key === 'bottom') {
        const s = key === 'top' ? 1 : -1;
        part.h = Math.max(2, part.h + v);
        part.c[1] += s * v / 2;
      } else {
        part.r = Math.max(2, part.r + v);
      }
    }
  }

  function applyPreview() {
    const c = state.cmd;
    if (!c) return;
    state.model = clone(c.base);
    if (c.id === 'extrude') {
      for (const s of state.sel.filter(x => x.type === 'face')) {
        const p = partById(s.part);
        if (p) pushFace(p, s.key, c.d, c.dir);
      }
    }
    if (c.id === 'fillet') {
      const s = state.sel.find(x => x.type === 'edge');
      if (s) {
        const p = partById(s.part);
        if (p) {
          const maxF = p.type === 'cyl'
            ? Math.min(p.r - 2, p.h / 2 - 2)
            : Math.min(p.s[0] / 2 - 1, p.s[2] / 2 - 1, p.s[1] / 2 - 1);
          p.fillet = clamp(Math.abs(c.d), 0, Math.max(0, maxF));
          p.chamfer = c.d < 0;
        }
      }
    }
    if (c.id === 'shell') {
      const p = selectedPart();
      if (p) {
        const maxS = p.type === 'cyl' ? p.r - 2 : Math.min(p.s[0], p.s[2]) / 2 - 1;
        p.shell = clamp(c.d, 0, Math.max(0, maxS));
      }
    }
    if (c.id === 'move') {
      const s = state.sel.find(x => x.type === 'solid');
      if (s) {
        const p = partById(s.part);
        const base = c.base.find(x => x.id === s.part);
        if (p && base) {
          const i = c.axis === 'X' ? 0 : c.axis === 'Y' ? 1 : 2;
          p.c[i] = base.c[i] + c.d;
        }
      }
    }
    syncInstances();
  }

  function commitCmd() {
    const c = state.cmd;
    if (!c) return;
    state.edit = null;
    if (c.id === 'measure') {
      if (c.points.length < 2) { showToast('MEASURE — TAP TWO POINTS'); return; }
      state.history.push({ model: clone(c.base), measurements: clone(c.baseMeasurements), rev: c.baseRev, groups: clone(c.baseGroups || state.groups) });
      state.future = [];
      state.measurements.push({ a: clone(c.points[0]), b: clone(c.points[1]) });
      state.rev = c.baseRev + 1;
      state.cmd = null;
      showToast('MEASUREMENT ADDED');
      render();
      return;
    }
    const label = c.id === 'fillet' && c.d < 0 ? 'CHAMFER' : CMD[c.id].label.toUpperCase();
    const value = c.id === 'extrude' || c.id === 'fillet' || c.id === 'shell' ? ` ${Math.abs(c.d).toFixed(1)} MM` : c.id === 'move' ? ` ${c.d.toFixed(1)} MM` : c.id === 'rotate' ? ` ${c.a.toFixed(0)}°` : '';
    const previewOnly = c.id === 'shell' || c.id === 'rotate' || c.id === 'boolean';
    if (previewOnly) {
      state.model = clone(c.base);
      state.sel = clone(c.baseSel);
      state.groups = clone(c.baseGroups || state.groups);
      state.rev = c.baseRev;
      state.cmd = null;
      showToast(`${label}${value} — PREVIEW ONLY · MODEL UNCHANGED`);
      render();
      return;
    }
    state.history.push({ model: clone(c.base), measurements: clone(c.baseMeasurements), rev: c.baseRev, groups: clone(c.baseGroups || state.groups) });
    state.future = [];
    state.rev = c.baseRev + 1;
    state.cmd = null;
    showToast(`${label}${value} — APPLIED`);
    render();
  }

  function cancelCmd() {
    const c = state.cmd;
    if (!c) return;
    state.edit = null;
    state.model = clone(c.base);
    state.measurements = clone(c.baseMeasurements);
    state.groups = clone(c.baseGroups || state.groups);
    state.rev = c.baseRev;
    state.sel = clone(c.baseSel);
    state.cmd = null;
    showToast('CANCELLED');
    render();
  }

  function snap() {
    return { model: clone(state.model), measurements: clone(state.measurements), rev: state.rev, groups: clone(state.groups) };
  }

  function pushHistory() {
    state.history.push(snap());
    state.future = [];
  }

  function restore(sn) {
    state.model = clone(sn.model);
    state.measurements = clone(sn.measurements);
    state.groups = clone(sn.groups || []);
    state.rev = sn.rev;
    state.cmd = null;
    state.sel = state.sel.filter(s => state.model.some(p => p.id === s.part));
    for (const g of state.groups) g.ids = g.ids.filter(id => state.model.some(p => p.id === id));
    state.groups = state.groups.filter(g => g.ids.length);
    render();
  }

  function undo() {
    if (state.cmd) { cancelCmd(); return; }
    if (!state.history.length) return;
    state.future.push(snap());
    restore(state.history.pop());
    showToast('UNDO');
  }

  function redo() {
    if (state.cmd) { cancelCmd(); return; }
    if (!state.future.length) return;
    state.history.push(snap());
    restore(state.future.pop());
    showToast('REDO');
  }

  function restoreHistory(i) {
    const sn = state.history[i];
    if (!sn) return;
    state.future.push(snap());
    state.history = state.history.slice(0, i);
    restore(sn);
    showToast(`RESTORED REV ${pad(sn.rev)}`);
  }

  /* ---------- model edits ---------- */
  function addPart(type) {
    pushHistory();
    const id = `p${state.nextId++}`;
    const n = state.model.filter(p => p.type === type).length + 1;
    const part = type === 'box'
      ? { id, name: `Box ${pad(n)}`, type: 'box', c: [45, 22, 25], s: [20, 20, 20] }
      : { id, name: `Cylinder ${pad(n)}`, type: 'cyl', c: [-45, 22, 25], r: 8, h: 20 };
    state.model.push(part);
    state.sel = [{ type: 'solid', part: id }];
    state.mode = 'solid';
    state.panel = null;
    state.rev++;
    showToast(`${type === 'box' ? 'BOX' : 'CYLINDER'} PLACED — ON THE PLATE`);
    render();
  }

  function deleteSelected() {
    const p = selectedPart();
    if (!p) { showToast('SELECT A SOLID FIRST'); return; }
    pushHistory();
    state.model = state.model.filter(x => x.id !== p.id);
    for (const g of state.groups) g.ids = g.ids.filter(id => id !== p.id);
    state.groups = state.groups.filter(g => g.ids.length);
    syncInstances();
    state.sel = [];
    state.rev++;
    showToast(`${p.name.toUpperCase()} DELETED — UNDO TO RESTORE`);
    render();
  }

  function duplicateSelected() {
    const p = selectedPart();
    if (!p) { showToast('SELECT A SOLID FIRST'); return; }
    pushHistory();
    const copy = clone(p);
    copy.id = `p${state.nextId++}`;
    copy.name = `${p.name} copy`;
    copy.c[0] += 20;
    state.model.push(copy);
    state.sel = [{ type: 'solid', part: copy.id }];
    state.mode = 'solid';
    state.rev++;
    showToast('DUPLICATED — OFFSET 20 MM');
    render();
  }

  function selectedIds() { return [...new Set(state.sel.map(s => s.part))]; }

  function groupSelection() {
    const ids = selectedIds();
    if (ids.length < 2) { showToast('SELECT TWO OR MORE SOLIDS'); return; }
    pushHistory();
    state.groups.push({ id: `g${state.nextGroup++}`, name: `Group ${pad(state.groups.length + 1)}`, ids, collapsed: false });
    state.rev++;
    showToast(`GROUPED ${ids.length} SOLIDS`);
    render();
  }

  function ungroup(id) {
    const i = state.groups.findIndex(g => g.id === id);
    if (i < 0) return;
    pushHistory();
    state.groups.splice(i, 1);
    state.rev++;
    showToast('UNGROUPED');
    render();
  }

  function pickGroup(id) {
    const g = state.groups.find(g => g.id === id);
    if (!g) return;
    state.mode = 'solid';
    state.sel = g.ids.filter(pid => partById(pid)).map(pid => ({ type: 'solid', part: pid }));
    state.panel = null;
    render();
  }

  function groupToggle(id, key) {
    const g = state.groups.find(g => g.id === id);
    if (!g) return;
    const parts = g.ids.map(partById).filter(Boolean);
    if (!parts.length) return;
    pushHistory();
    const next = !parts.every(p => p[key]);
    for (const p of parts) p[key] = next;
    if (key === 'hidden' && next) state.sel = state.sel.filter(s => !g.ids.includes(s.part));
    state.rev++;
    render();
  }

  function groupCollapse(id) {
    const g = state.groups.find(g => g.id === id);
    if (!g) return;
    g.collapsed = !g.collapsed;
    render();
  }

  function instanceSelected() {
    const p = selectedPart();
    if (!p) { showToast('SELECT A SOLID FIRST'); return; }
    pushHistory();
    const copy = clone(p);
    copy.id = `p${state.nextId++}`;
    copy.name = `${p.name} inst`;
    copy.c[0] += 20;
    copy.instanceOf = p.id;
    state.model.push(copy);
    state.sel = [{ type: 'solid', part: copy.id }];
    state.mode = 'solid';
    state.rev++;
    showToast('INSTANCE — LINKED COPY');
    render();
  }

  function makeUnique() {
    const ids = selectedIds().filter(id => { const p = partById(id); return p && p.instanceOf; });
    if (!ids.length) { showToast('NO INSTANCE SELECTED'); return; }
    pushHistory();
    for (const id of ids) delete partById(id).instanceOf;
    state.rev++;
    showToast('MADE UNIQUE');
    render();
  }

  function syncInstances() {
    for (const p of state.model) {
      if (!p.instanceOf) continue;
      const src = partById(p.instanceOf);
      if (!src) { delete p.instanceOf; continue; }
      p.type = src.type;
      if (src.s) p.s = clone(src.s); else delete p.s;
      if (src.r != null) p.r = src.r; else delete p.r;
      if (src.h != null) p.h = src.h; else delete p.h;
      p.fillet = src.fillet || 0;
      p.chamfer = !!src.chamfer;
      p.shell = src.shell || 0;
    }
  }

  function edgeEntriesForFace(f) {
    if (f.part.type === 'cyl' && (f.key === 'top' || f.key === 'bottom')) return [{ type: 'edge', part: f.part.id, key: f.key }];
    const out = [];
    for (let i = 0; i < f.pts.length; i++) out.push({ type: 'edge', part: f.part.id, key: f.key, e3: [f.pts[i], f.pts[(i + 1) % f.pts.length]] });
    return out;
  }

  function edgeDir(e3) {
    const d = [e3[1][0] - e3[0][0], e3[1][1] - e3[0][1], e3[1][2] - e3[0][2]];
    const l = Math.hypot(d[0], d[1], d[2]) || 1;
    return [d[0] / l, d[1] / l, d[2] / l];
  }

  function selectEdgeLoop(hit) {
    if (!hit) { showToast('SELECT AN EDGE FIRST'); return; }
    const f = buildFaces().find(f => f.part.id === hit.part && f.key === hit.key);
    if (!f) { showToast('NO EDGE LOOP'); return; }
    state.mode = 'edge';
    state.sel = edgeEntriesForFace(f);
    showToast(`LOOP · ${state.sel.length} EDGE${state.sel.length > 1 ? 'S' : ''}`);
    render();
  }

  function selectEdgeRing(hit) {
    if (!hit) { showToast('SELECT AN EDGE FIRST'); return; }
    if (!hit.e3) { selectEdgeLoop(hit); return; }
    const d = edgeDir(hit.e3), out = [], seen = new Set();
    for (const f of buildFaces().filter(f => f.part.id === hit.part)) {
      for (let i = 0; i < f.pts.length; i++) {
        const a = f.pts[i], b = f.pts[(i + 1) % f.pts.length];
        const dd = edgeDir([a, b]);
        if (Math.abs(dd[0] * d[0] + dd[1] * d[1] + dd[2] * d[2]) < .995) continue;
        const k = [a, b].map(p => p.map(v => v.toFixed(2)).join(',')).sort().join('|');
        if (seen.has(k)) continue;
        seen.add(k);
        out.push({ type: 'edge', part: f.part.id, key: f.key, e3: [a, b] });
      }
    }
    if (!out.length) { showToast('NO EDGE RING'); return; }
    state.mode = 'edge';
    state.sel = out.slice(0, 96);
    showToast(`RING · ${state.sel.length} EDGES`);
    render();
  }

  function resetModel() {
    state.model = initialParts();
    state.sel = [{ type: 'face', part: 'center', key: 'top' }];
    state.mode = 'face';
    state.cmd = null;
    state.panel = null;
    state.pop = null;
    state.edit = null;
    state.hover = null;
    state.handles = [];
    state.measurements = [];
    state.groups = [];
    state.nextGroup = 1;
    state.history = [];
    state.future = [];
    state.rev = 4;
    state.nextId = 1;
    state.yaw = VIEWS.ISO.yaw;
    state.pitch = VIEWS.ISO.pitch;
    state.roll = 0;
    state.zoom = defaultZoom();
    state.zoomManual = false;
    state.pan = [0, 0];
    state.view = 'ISO';
    showToast('NEW SHEET — BRACKET V4');
    render();
  }

  /* ---------- picking ---------- */
  function visibleFaces() {
    const faces = buildFaces();
    const out = [];
    for (const f of faces) {
      const vn = rotateVec(f.n);
      const front = vn[2] > 0;
      if (!front && !state.xray) continue;
      const pts = f.pts.map(project);
      let depth = 0;
      for (const p of pts) depth += p[2];
      out.push({ ...f, s: pts, depth: depth / pts.length, front });
    }
    out.sort((a, b) => a.depth - b.depth);
    return out;
  }

  function pip(pt, poly) {
    let inside = false;
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
      const a = poly[i], b = poly[j];
      if ((a[1] > pt[1]) !== (b[1] > pt[1]) && pt[0] < (b[0] - a[0]) * (pt[1] - a[1]) / (b[1] - a[1]) + a[0]) inside = !inside;
    }
    return inside;
  }

  function segDist(p, a, b) {
    const dx = b[0] - a[0], dy = b[1] - a[1];
    const l = dx * dx + dy * dy || 1;
    let t = ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / l;
    t = clamp(t, 0, 1);
    return Math.hypot(p[0] - a[0] - t * dx, p[1] - a[1] - t * dy);
  }

  function snapPoints() {
    const out = [];
    for (const p of state.model) {
      if (p.hidden) continue;
      if (p.type === 'box') {
        for (const sx of [-1, 1]) for (const sy of [-1, 1]) for (const sz of [-1, 1]) {
          out.push({ part: p.id, q: [p.c[0] + sx * p.s[0] / 2, p.c[1] + sy * p.s[1] / 2, p.c[2] + sz * p.s[2] / 2], label: 'END' });
        }
      } else {
        out.push({ part: p.id, q: [p.c[0], p.c[1] + p.h / 2, p.c[2]], label: 'CENTER' });
        out.push({ part: p.id, q: [p.c[0], p.c[1] - p.h / 2, p.c[2]], label: 'CENTER' });
      }
    }
    return out;
  }

  function pickFace(x, y) {
    const faces = visibleFaces();
    for (let i = faces.length - 1; i >= 0; i--) {
      const f = faces[i];
      if (pip([x, y], f.s)) return { type: 'face', part: f.part.id, key: f.key };
    }
    return null;
  }

  function pickEdge(x, y) {
    let best = 16, hit = null;
    for (const f of visibleFaces()) {
      for (let i = 0; i < f.s.length; i++) {
        const a = f.s[i], b = f.s[(i + 1) % f.s.length];
        const d = segDist([x, y], a, b);
        if (d < best) { best = d; hit = { type: 'edge', part: f.part.id, key: f.key, edge: [a, b], e3: [f.pts[i], f.pts[(i + 1) % f.pts.length]] }; }
      }
    }
    return hit;
  }

  function pickPoint(x, y) {
    let best = 22, hit = null;
    for (const s of snapPoints()) {
      const q = project(s.q);
      const d = Math.hypot(q[0] - x, q[1] - y);
      if (d < best) { best = d; hit = { type: 'point', part: s.part, q: s.q, label: s.label }; }
    }
    return hit;
  }

  function pick(x, y) {
    if (state.mode === 'point') return pickPoint(x, y);
    if (state.mode === 'edge') return pickEdge(x, y);
    if (state.mode === 'all') return pickEdge(x, y) || pickFace(x, y);
    const f = pickFace(x, y);
    if (!f) return null;
    return state.mode === 'solid' ? { type: 'solid', part: f.part } : f;
  }

  function hoverPick(x, y) {
    if (state.mode === 'point') return pickPoint(x, y);
    if (state.mode === 'edge') return pickEdge(x, y);
    if (state.mode === 'all') return pickEdge(x, y) || pickFace(x, y);
    const f = pickFace(x, y);
    if (!f) return null;
    return state.mode === 'solid' ? { ...f, type: 'solid' } : f;
  }

  function updateHover(x, y) {
    const gh = (state.handles || []).find(h => segDist([x, y], [h.ax0, h.ay0], [h.x, h.y]) < 14);
    if (gh) {
      if (state.hover) { state.hover = null; draw(); }
      canvas.style.cursor = 'move';
      return;
    }
    const h = (state.cmd && state.cmd.id === 'measure') ? pickPoint(x, y) : hoverPick(x, y);
    state.hover = h;
    state.hoverPt = [x, y];
    canvas.style.cursor = state.boxMode ? 'crosshair' : h ? 'pointer' : (state.cmd ? 'crosshair' : 'grab');
    draw();
  }

  function drawHover() {
    const h = state.hover;
    if (!h) return;
    const pt = state.hoverPt || [0, 0];
    if (h.type === 'point') {
      const q = project(h.q);
      ctx.save();
      ctx.strokeStyle = 'rgba(255,90,31,.7)'; ctx.lineWidth = 1.4;
      ctx.beginPath(); ctx.arc(q[0], q[1], 6, 0, Math.PI * 2); ctx.stroke();
      ctx.restore();
      label(h.label || 'SNAP', Math.min(q[0] + 12, CW - 60), Math.max(70, q[1] - 12));
      return;
    }
    if (h.type === 'edge') {
      if (!h.edge) return;
      ctx.save();
      ctx.strokeStyle = 'rgba(255,90,31,.75)'; ctx.lineWidth = 2.2;
      ctx.beginPath(); ctx.moveTo(h.edge[0][0], h.edge[0][1]); ctx.lineTo(h.edge[1][0], h.edge[1][1]); ctx.stroke();
      ctx.restore();
      const p = partById(h.part);
      label(`EDGE · ${(p ? p.name : '').toUpperCase()}`, Math.min(pt[0] + 14, CW - 120), Math.max(70, pt[1] - 14));
      return;
    }
    const f = visibleFaces().find(x => x.part.id === h.part && x.key === h.key);
    if (!f) return;
    ctx.save();
    ctx.beginPath();
    ctx.moveTo(f.s[0][0], f.s[0][1]);
    for (let i = 1; i < f.s.length; i++) ctx.lineTo(f.s[i][0], f.s[i][1]);
    ctx.closePath();
    ctx.fillStyle = 'rgba(255,90,31,.07)';
    ctx.fill();
    ctx.strokeStyle = 'rgba(255,90,31,.5)';
    ctx.lineWidth = 1.4;
    ctx.stroke();
    ctx.restore();
    const name = h.type === 'solid' ? f.part.name.toUpperCase() : `${faceName(f)} · ${f.part.name.toUpperCase()}`;
    label(name, Math.min(pt[0] + 14, CW - 150), Math.max(70, pt[1] - 14));
  }

  function applyBoxSelect(b, addMode) {
    const x0 = Math.min(b.x0, b.x1), x1 = Math.max(b.x0, b.x1);
    const y0 = Math.min(b.y0, b.y1), y1 = Math.max(b.y0, b.y1);
    const inside = q => q[0] >= x0 && q[0] <= x1 && q[1] >= y0 && q[1] <= y1;
    const hits = [], seen = new Set();
    const add = h => {
      const k = `${h.type}:${h.part}:${h.key || ''}`;
      if (!seen.has(k)) { seen.add(k); hits.push(h); }
    };
    if (state.mode === 'solid' || state.mode === 'all') {
      for (const p of state.model) {
        if (p.hidden) continue;
        const faces = buildFaces().filter(f => f.part.id === p.id);
        if (inside(project(p.c)) || faces.some(f => f.pts.some(q => inside(project(q))))) add({ type: 'solid', part: p.id });
      }
    } else if (state.mode === 'face') {
      for (const f of visibleFaces()) if (inside(project(faceCenter(f)))) add({ type: 'face', part: f.part.id, key: f.key });
    } else if (state.mode === 'edge') {
      for (const f of visibleFaces()) {
        for (let i = 0; i < f.s.length; i++) {
          const a = f.s[i], d = f.s[(i + 1) % f.s.length];
          if (inside(a) || inside(d) || inside([(a[0] + d[0]) / 2, (a[1] + d[1]) / 2])) add({ type: 'edge', part: f.part.id, key: f.key, edge: [a, d], e3: [f.pts[i], f.pts[(i + 1) % f.pts.length]] });
        }
      }
    } else if (state.mode === 'point') {
      for (const s of snapPoints()) if (inside(project(s.q))) add({ type: 'point', part: s.part, q: s.q, label: s.label });
    }
    const merged = addMode ? [...state.sel] : [], have = new Set(merged.map(s => `${s.type}:${s.part}:${s.key || ''}`));
    for (const h of hits) {
      const k = `${h.type}:${h.part}:${h.key || ''}`;
      if (!have.has(k)) { have.add(k); merged.push(h); }
    }
    state.sel = merged;
    state.panel = null;
    state.hover = null;
    state.boxMode = false;
    showToast(`${hits.length} IN BOX`);
    render();
  }

  function tap(x, y, addMod, altMod, ctrlMod) {
    state.pop = null;
    if (state.cmd && state.cmd.id === 'measure') {
      const p = pickPoint(x, y);
      if (p) {
        if (state.cmd.points.length >= 2) state.cmd.points = [];
        state.cmd.points.push(p.q);
        render();
      }
      return;
    }
    if (state.cmd) {
      if (state.add || addMod) {
        const hit = pick(x, y);
        const want = state.cmd.id === 'fillet' ? 'edge' : 'face';
        if (hit && hit.type === want) {
          const exists = state.sel.findIndex(s => s.type === hit.type && s.part === hit.part && s.key === hit.key);
          if (exists >= 0) state.sel.splice(exists, 1); else state.sel.push(hit);
          applyPreview();
          render();
        }
      }
      return;
    }
    const hit = pick(x, y);
    state.panel = null;
    if (hit && hit.type === 'edge' && (altMod || ctrlMod)) {
      if (ctrlMod) selectEdgeRing(hit); else selectEdgeLoop(hit);
      return;
    }
    if (!hit) { if (!addMod) state.sel = []; }
    else if (state.add || addMod) {
      const i = state.sel.findIndex(s => s.type === hit.type && s.part === hit.part && s.key === hit.key);
      if (i >= 0) state.sel.splice(i, 1); else state.sel.push(hit);
    } else state.sel = [hit];
    render();
  }

  /* ---------- canvas drawing ---------- */
  let dotPattern = null, dotPatternTheme = '';
  function getDotPattern() {
    if (dotPattern && dotPatternTheme === state.theme) return dotPattern;
    const c = document.createElement('canvas');
    c.width = 4; c.height = 4;
    const g = c.getContext('2d');
    g.fillStyle = state.theme === 'paper' ? '#141413' : '#EBEAE4';
    g.beginPath(); g.arc(2, 2, .9, 0, Math.PI * 2); g.fill();
    dotPattern = ctx.createPattern(c, 'repeat');
    dotPatternTheme = state.theme;
    return dotPattern;
  }

  /* Infinite ground grid: cover the viewport from the projected lattice. */
  function drawGrid() {
    if (!state.grid) return;
    const ink = state.theme === 'paper' ? 'rgba(20,20,19,.09)' : 'rgba(235,234,228,.08)';
    const axis = state.theme === 'paper' ? 'rgba(20,20,19,.28)' : 'rgba(235,234,228,.24)';
    ctx.save();
    ctx.lineWidth = 1;
    const o = project([0, 0, 0]);
    const ex = project([10, 0, 0]);
    const ez = project([0, 0, 10]);
    const ax = ex[0] - o[0], ay = ex[1] - o[1];
    const bx = ez[0] - o[0], by = ez[1] - o[1];
    const det = ax * by - ay * bx;
    if (Math.abs(det) > .02) {
      let iMin = Infinity, iMax = -Infinity, jMin = Infinity, jMax = -Infinity;
      for (const [px, py] of [[0, 0], [CW, 0], [0, CH], [CW, CH]]) {
        const dx = px - o[0], dy = py - o[1];
        const i = (dx * by - dy * bx) / det;
        const j = (ax * dy - ay * dx) / det;
        iMin = Math.min(iMin, i); iMax = Math.max(iMax, i);
        jMin = Math.min(jMin, j); jMax = Math.max(jMax, j);
      }
      iMin = Math.floor(iMin) - 1; iMax = Math.ceil(iMax) + 1;
      jMin = Math.floor(jMin) - 1; jMax = Math.ceil(jMax) + 1;
      ctx.strokeStyle = ink;
      ctx.beginPath();
      for (let i = iMin; i <= iMax; i++) {
        const px = o[0] + i * ax, py = o[1] + i * ay;
        ctx.moveTo(px + jMin * bx, py + jMin * by);
        ctx.lineTo(px + jMax * bx, py + jMax * by);
      }
      for (let j = jMin; j <= jMax; j++) {
        const px = o[0] + j * bx, py = o[1] + j * by;
        ctx.moveTo(px + iMin * ax, py + iMin * ay);
        ctx.lineTo(px + iMax * ax, py + iMax * ay);
      }
      ctx.stroke();
    }
    ctx.strokeStyle = axis;
    const x0 = project([0, 0, 0]), x1 = project([70, 0, 0]);
    const z0 = project([0, 0, 0]), z1 = project([0, 0, 70]);
    const y0 = project([0, 0, 0]), y1 = project([0, 70, 0]);
    ctx.beginPath(); ctx.moveTo(x0[0], x0[1]); ctx.lineTo(x1[0], x1[1]); ctx.stroke();
    ctx.beginPath(); ctx.moveTo(z0[0], z0[1]); ctx.lineTo(z1[0], z1[1]); ctx.stroke();
    ctx.strokeStyle = ACCENT;
    ctx.beginPath(); ctx.moveTo(y0[0], y0[1]); ctx.lineTo(y1[0], y1[1]); ctx.stroke();
    ctx.fillStyle = state.theme === 'paper' ? 'rgba(20,20,19,.5)' : 'rgba(235,234,228,.5)';
    ctx.font = `10px ${MONO}`;
    ctx.fillText('X', x1[0] + 5, x1[1] + 3);
    ctx.fillText('Z', z1[0] + 5, z1[1] + 3);
    ctx.fillStyle = ACCENT;
    ctx.fillText('Y', y1[0] + 5, y1[1] + 3);
    ctx.restore();
  }

  function circleLoop(p, radius, y, n = 48) {
    const out = [];
    for (let i = 0; i < n; i++) {
      const a = i / n * Math.PI * 2;
      out.push([p.c[0] + radius * Math.cos(a), y, p.c[2] + radius * Math.sin(a)]);
    }
    return out;
  }

  function rectLoop(p, hx, hz, y) {
    return [
      [p.c[0] + hx, y, p.c[2] - hz], [p.c[0] + hx, y, p.c[2] + hz],
      [p.c[0] - hx, y, p.c[2] + hz], [p.c[0] - hx, y, p.c[2] - hz]
    ];
  }

  /* Rounded rim: ring of loops from the wall top to the inset top face. */
  function rimLoop(p, f, t) {
    const topY = p.c[1] + p.h / 2;
    const e = p.chamfer ? t : Math.sin(t * Math.PI / 2);
    const y = topY - f * (1 - e);
    if (p.type === 'cyl') return circleLoop(p, Math.max(1, p.r - f + f * Math.cos(t * Math.PI / 2) * (p.chamfer ? 0 : 1) - (p.chamfer ? f * t : 0)), y);
    return rectLoop(p, Math.max(1, p.s[0] / 2 - f * (p.chamfer ? t : 1 - Math.cos(t * Math.PI / 2))), Math.max(1, p.s[2] / 2 - f * (p.chamfer ? t : 1 - Math.cos(t * Math.PI / 2))), y);
  }

  function drawRimBand(p) {
    const f = p.type === 'cyl'
      ? Math.min(p.fillet || 0, p.r - 2, p.h / 2 - 2)
      : Math.min(p.fillet || 0, p.s[0] / 2 - 1, p.s[2] / 2 - 1, p.s[1] / 2 - 1);
    if (f <= 0) return;
    const steps = 6, loops = [];
    for (let j = 0; j <= steps; j++) loops.push(rimLoop(p, f, j / steps));
    const ink = state.theme === 'paper' ? '20,20,19' : '235,234,228';
    for (let j = 0; j < steps; j++) {
      const A = loops[j], B = loops[j + 1], n = A.length;
      const alpha = .03 + .22 * Math.pow(1 - (j + .5) / steps, 1.4);
      ctx.fillStyle = `rgba(${ink},${alpha.toFixed(3)})`;
      for (let i = 0; i < n; i++) {
        const q = [project(A[i]), project(A[(i + 1) % n]), project(B[(i + 1) % n]), project(B[i])];
        ctx.beginPath();
        ctx.moveTo(q[0][0], q[0][1]);
        for (let k = 1; k < 4; k++) ctx.lineTo(q[k][0], q[k][1]);
        ctx.closePath();
        ctx.fill();
      }
    }
    for (let j = 0; j <= steps; j++) {
      const L = loops[j], strong = j === 0 || j === steps;
      ctx.beginPath();
      const s0 = project(L[0]);
      ctx.moveTo(s0[0], s0[1]);
      for (let i = 1; i < L.length; i++) { const q = project(L[i]); ctx.lineTo(q[0], q[1]); }
      ctx.closePath();
      ctx.strokeStyle = `rgba(${ink},${strong ? .6 : .3})`;
      ctx.lineWidth = strong ? 1.2 : .8;
      ctx.stroke();
    }
    /* light catch on the upper part of the round */
    const hl = loops[Math.max(1, steps - 2)];
    ctx.save();
    ctx.beginPath();
    const h0 = project(hl[0]);
    ctx.moveTo(h0[0], h0[1]);
    for (let i = 1; i < hl.length; i++) { const q = project(hl[i]); ctx.lineTo(q[0], q[1]); }
    ctx.closePath();
    ctx.strokeStyle = state.theme === 'paper' ? 'rgba(255,255,255,.65)' : 'rgba(255,255,255,.22)';
    ctx.lineWidth = 1.4;
    ctx.stroke();
    ctx.restore();
  }

  /* Shell preview: dashed wall line inside the selected top face. */
  function drawShellPreview(p) {
    const w = p.shell || 0;
    if (w <= 0) return;
    const y = p.c[1] + p.h / 2 + .1;
    const pts = p.type === 'cyl'
      ? circleLoop(p, Math.max(1, p.r - w), y, 40)
      : rectLoop(p, Math.max(1, p.s[0] / 2 - w), Math.max(1, p.s[2] / 2 - w), y);
    ctx.save();
    ctx.strokeStyle = ACCENT;
    ctx.lineWidth = 1.2;
    ctx.setLineDash([4, 4]);
    ctx.beginPath();
    const q0 = project(pts[0]);
    ctx.moveTo(q0[0], q0[1]);
    for (let i = 1; i < pts.length; i++) { const q = project(pts[i]); ctx.lineTo(q[0], q[1]); }
    ctx.closePath();
    ctx.stroke();
    ctx.restore();
  }

  function drawBox() {
    const b = state.boxSel;
    if (!b) return;
    const x = Math.min(b.x0, b.x1), y = Math.min(b.y0, b.y1);
    const w = Math.abs(b.x1 - b.x0), h = Math.abs(b.y1 - b.y0);
    ctx.save();
    ctx.fillStyle = 'rgba(255,90,31,.08)';
    ctx.fillRect(x, y, w, h);
    ctx.strokeStyle = 'rgba(255,90,31,.8)';
    ctx.lineWidth = 1.2;
    ctx.setLineDash([5, 4]);
    ctx.strokeRect(x, y, w, h);
    ctx.setLineDash([]);
    ctx.restore();
  }

  function drawFace(f, selected, partSelected) {
    const pts = f.s;
    ctx.beginPath();
    ctx.moveTo(pts[0][0], pts[0][1]);
    for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1]);
    ctx.closePath();
    if (!state.wire) {
      const bg = state.theme === 'paper' ? '#E8E7E2' : '#0F0F0E';
      ctx.fillStyle = bg;
      ctx.fill();
      const light = [-.35, .8, .45];
      const lm = Math.hypot(...light);
      const shade = .2 + .8 * Math.max(0, (f.n[0] * light[0] + f.n[1] * light[1] + f.n[2] * light[2]) / lm);
      ctx.save();
      ctx.globalAlpha = state.xray ? .18 : (.08 + .5 * (1 - shade));
      ctx.fillStyle = getDotPattern();
      ctx.fill();
      ctx.restore();
      if (selected) {
        ctx.save();
        ctx.fillStyle = 'rgba(255,90,31,.16)';
        ctx.fill();
        ctx.restore();
      } else if (partSelected) {
        ctx.save();
        ctx.fillStyle = 'rgba(255,90,31,.07)';
        ctx.fill();
        ctx.restore();
      }
    } else if (selected || partSelected) {
      ctx.save();
      ctx.fillStyle = selected ? 'rgba(255,90,31,.12)' : 'rgba(255,90,31,.05)';
      ctx.fill();
      ctx.restore();
    }
    const edge = state.theme === 'paper' ? 'rgba(20,20,19,.78)' : 'rgba(235,234,228,.72)';
    if (f.cap || !f.side) {
      ctx.strokeStyle = selected ? ACCENT : partSelected ? 'rgba(255,90,31,.8)' : edge;
      ctx.lineWidth = selected ? 2 : 1;
      ctx.stroke();
    }
    if (f.cap && f.key === 'top') {
      const p = f.part;
      const fil = Math.min(p.fillet || 0, p.r - 2, p.h / 2 - 2);
      const capR = Math.max(1, p.r - Math.max(0, fil));
      const holeR = Math.min(p.r * .52, capR * .8);
      const hole = [];
      for (let i = 0; i < 32; i++) {
        const a = i / 32 * Math.PI * 2;
        hole.push(project([p.c[0] + holeR * Math.cos(a), p.c[1] + p.h / 2 + .05, p.c[2] + holeR * Math.sin(a)]));
      }
      ctx.beginPath();
      ctx.moveTo(hole[0][0], hole[0][1]);
      for (let i = 1; i < hole.length; i++) ctx.lineTo(hole[i][0], hole[i][1]);
      ctx.closePath();
      if (!state.wire) {
        ctx.fillStyle = state.theme === 'paper' ? '#2A2925' : '#050505';
        ctx.fill();
      }
      ctx.strokeStyle = state.theme === 'paper' ? 'rgba(20,20,19,.6)' : 'rgba(235,234,228,.25)';
      ctx.lineWidth = 1;
      ctx.stroke();
    }
    if (f.key === 'top' && (f.part.fillet || 0) > 0 && !state.wire) {
      drawRimBand(f.part);
      ctx.save();
      ctx.beginPath();
      ctx.moveTo(pts[0][0], pts[0][1]);
      for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1]);
      ctx.closePath();
      ctx.strokeStyle = selected ? ACCENT : partSelected ? 'rgba(255,90,31,.8)' : edge;
      ctx.lineWidth = selected ? 2 : 1;
      ctx.stroke();
      ctx.restore();
    }
    if (f.key === 'top' && (f.part.shell || 0) > 0) drawShellPreview(f.part);
  }

  function drawCylinderSilhouettes() {
    const edge = state.theme === 'paper' ? 'rgba(20,20,19,.78)' : 'rgba(235,234,228,.72)';
    ctx.strokeStyle = edge;
    ctx.lineWidth = 1;
    for (const p of state.model) {
      if (p.hidden || p.type !== 'cyl') continue;
      const top = [], bottom = [], yTop = p.c[1] + p.h / 2 - Math.min(p.fillet || 0, p.r - 2, p.h / 2 - 2);
      for (let i = 0; i < 32; i++) {
        const a = i / 32 * Math.PI * 2;
        top.push(project([p.c[0] + p.r * Math.cos(a), yTop, p.c[2] + p.r * Math.sin(a)]));
        bottom.push(project([p.c[0] + p.r * Math.cos(a), p.c[1] - p.h / 2, p.c[2] + p.r * Math.sin(a)]));
      }
      let min = 0, max = 0;
      for (let i = 1; i < top.length; i++) {
        if (top[i][0] < top[min][0]) min = i;
        if (top[i][0] > top[max][0]) max = i;
      }
      for (const i of [min, max]) {
        ctx.beginPath(); ctx.moveTo(top[i][0], top[i][1]); ctx.lineTo(bottom[i][0], bottom[i][1]); ctx.stroke();
      }
    }
  }

  function drawEdgeSelection(s) {
    const p = partById(s.part);
    if (!p) return;
    if (p.type === 'cyl' && (s.key === 'top' || s.key === 'bottom')) {
      const yEdge = s.key === 'top'
        ? p.c[1] + p.h / 2 - Math.min(p.fillet || 0, p.r - 2, p.h / 2 - 2)
        : p.c[1] - p.h / 2;
      const pts = [];
      for (let i = 0; i <= 48; i++) {
        const a = i / 48 * Math.PI * 2;
        pts.push(project([p.c[0] + p.r * Math.cos(a), yEdge, p.c[2] + p.r * Math.sin(a)]));
      }
      ctx.save();
      ctx.strokeStyle = ACCENT;
      ctx.lineWidth = 2.4;
      if (state.sel.length === 1) { ctx.shadowColor = 'rgba(255,90,31,.8)'; ctx.shadowBlur = 8; }
      ctx.beginPath(); ctx.moveTo(pts[0][0], pts[0][1]);
      for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1]);
      ctx.stroke();
      ctx.restore();
      return;
    }
    const e = s.e3 ? [project(s.e3[0]), project(s.e3[1])] : s.edge;
    if (!e) return;
    ctx.save();
    ctx.strokeStyle = ACCENT; ctx.lineWidth = 2.4;
    if (state.sel.length === 1) { ctx.shadowColor = 'rgba(255,90,31,.8)'; ctx.shadowBlur = 8; }
    ctx.beginPath(); ctx.moveTo(e[0][0], e[0][1]); ctx.lineTo(e[1][0], e[1][1]); ctx.stroke();
    ctx.restore();
  }

  function drawSelection() {
    const rims = new Set();
    for (const s of state.sel) {
      if (s.type !== 'edge') continue;
      if (s.key === 'top' || s.key === 'bottom') {
        const k = `${s.part}:${s.key}`;
        if (rims.has(k)) continue;
        rims.add(k);
      }
      drawEdgeSelection(s);
    }
    for (const s of state.sel) {
      if (s.type !== 'point') continue;
      const q = project(s.q);
      ctx.save();
      ctx.strokeStyle = ACCENT; ctx.lineWidth = 1.6;
      ctx.beginPath(); ctx.arc(q[0], q[1], 7, 0, Math.PI * 2); ctx.stroke();
      ctx.fillStyle = ACCENT; ctx.beginPath(); ctx.arc(q[0], q[1], 2.2, 0, Math.PI * 2); ctx.fill();
      ctx.restore();
    }
    const f = selectedFace();
    if (f) {
      const c = faceCenter(f);
      const q = project(c);
      if (f.part.type === 'cyl' && f.key === 'top') {
        const r = f.part.r;
        const edge = project([f.part.c[0] + r, f.part.c[1] + f.part.h / 2, f.part.c[2]]);
        ctx.save();
        ctx.strokeStyle = ACCENT; ctx.lineWidth = 1;
        ctx.setLineDash([3, 3]);
        ctx.beginPath(); ctx.moveTo(q[0], q[1]); ctx.lineTo(edge[0], edge[1]); ctx.stroke();
        ctx.setLineDash([]);
        ctx.fillStyle = ACCENT;
        ctx.beginPath(); ctx.arc(edge[0], edge[1], 2.5, 0, Math.PI * 2); ctx.fill();
        label(`Ø${(r * 2 / 10).toFixed(2)}`, edge[0] + 8, edge[1] - 8);
        ctx.restore();
      }
    }
  }

  function label(text, x, y) {
    ctx.save();
    ctx.font = `10px ${MONO}`;
    const w = ctx.measureText(text).width;
    ctx.fillStyle = state.theme === 'paper' ? 'rgba(232,231,226,.9)' : 'rgba(15,15,14,.9)';
    ctx.fillRect(x - 4, y - 12, w + 8, 17);
    ctx.fillStyle = state.theme === 'paper' ? '#141413' : '#EBEAE4';
    ctx.fillText(text, x, y);
    ctx.restore();
  }

  function drawCommandGizmo() {
    const c = state.cmd;
    state.handle = null;
    state.handles = [];
    if (!c) return;
    if (c.id === 'extrude') {
      const f = selectedFace();
      if (!f) return;
      const center = faceCenter(f);
      const normal = f.n;
      const end = [center[0] + normal[0] * c.d, center[1] + normal[1] * c.d, center[2] + normal[2] * c.d];
      const a = project(center), b = project(end);
      ctx.save();
      ctx.strokeStyle = ACCENT; ctx.lineWidth = 2;
      ctx.shadowColor = 'rgba(255,90,31,.9)'; ctx.shadowBlur = 10;
      ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.stroke();
      const dx = b[0] - a[0], dy = b[1] - a[1], m = Math.hypot(dx, dy) || 1;
      const ux = dx / m, uy = dy / m;
      ctx.beginPath();
      ctx.moveTo(b[0] + ux * 8, b[1] + uy * 8);
      ctx.lineTo(b[0] - uy * 4.5, b[1] + ux * 4.5);
      ctx.lineTo(b[0] + uy * 4.5, b[1] - ux * 4.5);
      ctx.closePath(); ctx.fillStyle = ACCENT; ctx.fill();
      ctx.beginPath(); ctx.arc(b[0], b[1], 5, 0, Math.PI * 2); ctx.fillStyle = '#FFF3E6'; ctx.fill();
      ctx.restore();
      label(`${c.d.toFixed(1)} mm`, b[0] + 12, b[1] - 12);
      state.handle = { x: b[0], y: b[1], value: c.d, kind: 'extrude' };
    }
    if (c.id === 'move') {
      const p = selectedPart();
      if (!p) return;
      const o = p.c;
      const LEN = Math.min(80, Math.max(28, p.type === 'cyl' ? p.r * 2.4 : Math.max(p.s[0], p.s[2]) * .6));
      const axes = [['X', [1, 0, 0]], ['Y', [0, 1, 0]], ['Z', [0, 0, 1]]];
      const muted = state.theme === 'paper' ? 'rgba(20,20,19,.58)' : 'rgba(235,234,228,.55)';
      let activeTip = null;
      for (const [name, v] of axes) {
        const a = project(o), b = project([o[0] + v[0] * LEN, o[1] + v[1] * LEN, o[2] + v[2] * LEN]);
        const d0 = Math.hypot(b[0] - a[0], b[1] - a[1]);
        if (d0 < 10) continue;
        const active = c.axis === name;
        const ux = (b[0] - a[0]) / d0, uy = (b[1] - a[1]) / d0;
        ctx.save();
        ctx.strokeStyle = active ? ACCENT : muted;
        ctx.lineWidth = active ? 2.2 : 1.4;
        ctx.shadowColor = active ? 'rgba(255,90,31,.8)' : 'transparent';
        ctx.shadowBlur = active ? 8 : 0;
        ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.stroke();
        ctx.beginPath();
        ctx.moveTo(b[0] + ux * 7, b[1] + uy * 7);
        ctx.lineTo(b[0] - uy * 3.6, b[1] + ux * 3.6);
        ctx.lineTo(b[0] + uy * 3.6, b[1] - ux * 3.6);
        ctx.closePath();
        ctx.fillStyle = active ? ACCENT : muted;
        ctx.fill();
        ctx.restore();
        ctx.save();
        ctx.font = `9px ${MONO}`;
        ctx.fillStyle = active ? ACCENT : muted;
        ctx.fillText(name, b[0] + ux * 10 + 2, b[1] + uy * 10 + 3);
        ctx.restore();
        state.handles.push({ ax: name, ax0: a[0], ay0: a[1], x: b[0], y: b[1], dir: [ux, uy], scale: Math.max(.25, d0 / LEN) });
        if (active) activeTip = b;
      }
      const q = project(o);
      ctx.save();
      ctx.beginPath(); ctx.arc(q[0], q[1], 4.5, 0, Math.PI * 2);
      ctx.fillStyle = state.theme === 'paper' ? '#E8E7E2' : '#0F0F0E';
      ctx.fill();
      ctx.strokeStyle = ACCENT; ctx.lineWidth = 1.6; ctx.stroke();
      ctx.restore();
      if (activeTip) label(`${c.d.toFixed(1)} mm`, activeTip[0] + 12, activeTip[1] - 12);
    }
    if (c.id === 'rotate') {
      const p = selectedPart();
      if (!p) return;
      const o = project(p.c), R = 40;
      const sweep = c.a * Math.PI / 180, dir = sweep < 0 ? -1 : 1;
      ctx.save();
      ctx.strokeStyle = ACCENT; ctx.lineWidth = 2;
      ctx.shadowColor = 'rgba(255,90,31,.9)'; ctx.shadowBlur = 10;
      ctx.beginPath(); ctx.arc(o[0], o[1], R, -Math.PI / 2, -Math.PI / 2 + sweep, dir < 0);
      ctx.stroke();
      const ea = -Math.PI / 2 + sweep;
      const ex = o[0] + R * Math.cos(ea), ey = o[1] + R * Math.sin(ea);
      ctx.beginPath(); ctx.arc(ex, ey, 4, 0, Math.PI * 2); ctx.fillStyle = ACCENT; ctx.fill();
      ctx.restore();
      label(`${c.a.toFixed(0)}°`, ex + 10, ey - 8);
    }
  }

  function drawMeasure() {
    const all = [...state.measurements];
    if (state.cmd && state.cmd.id === 'measure' && state.cmd.points.length === 2) {
      all.push({ a: state.cmd.points[0], b: state.cmd.points[1], hot: true });
    }
    for (const d of all) {
      const a = project(d.a), b = project(d.b);
      ctx.save();
      ctx.strokeStyle = d.hot ? ACCENT : (state.theme === 'paper' ? 'rgba(20,20,19,.65)' : 'rgba(235,234,228,.6)');
      ctx.lineWidth = 1;
      ctx.setLineDash([3, 3]);
      ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.stroke();
      ctx.setLineDash([]);
      for (const q of [a, b]) {
        ctx.fillStyle = d.hot ? ACCENT : (state.theme === 'paper' ? '#141413' : '#EBEAE4');
        ctx.beginPath(); ctx.arc(q[0], q[1], 2.4, 0, Math.PI * 2); ctx.fill();
      }
      const dist = Math.hypot(d.a[0] - d.b[0], d.a[1] - d.b[1], d.a[2] - d.b[2]) / 10;
      label(`${dist.toFixed(2)} mm`, (a[0] + b[0]) / 2 + 6, (a[1] + b[1]) / 2 - 6);
      ctx.restore();
    }
    if (state.cmd && state.cmd.id === 'measure') {
      for (const p of state.cmd.points) {
        const q = project(p);
        ctx.save();
        ctx.strokeStyle = ACCENT; ctx.lineWidth = 1.4;
        ctx.beginPath(); ctx.arc(q[0], q[1], 7, 0, Math.PI * 2); ctx.stroke();
        ctx.fillStyle = ACCENT; ctx.beginPath(); ctx.arc(q[0], q[1], 2.2, 0, Math.PI * 2); ctx.fill();
        ctx.restore();
      }
      for (const s of snapPoints()) {
        const q = project(s.q);
        ctx.save();
        ctx.fillStyle = state.theme === 'paper' ? 'rgba(20,20,19,.35)' : 'rgba(235,234,228,.35)';
        ctx.beginPath(); ctx.arc(q[0], q[1], 1.6, 0, Math.PI * 2); ctx.fill();
        ctx.restore();
      }
    }
  }

  function draw() {
    ctx.clearRect(0, 0, CW, CH);
    drawGrid();
    const faces = visibleFaces();
    for (const f of faces) {
      drawFace(f, isFaceSelected(f), isPartSelected(f.part));
    }
    drawCylinderSilhouettes();
    drawHover();
    drawBox();
    drawSelection();
    drawMeasure();
    drawCommandGizmo();
  }

  /* ---------- compass ---------- */
  function drawCompass() {
    const axes = [['X', [1, 0, 0]], ['Y', [0, 1, 0]], ['Z', [0, 0, 1]]].map(([n, v]) => {
      const r = rotateVec(v), roll = state.roll || 0;
      const x = r[0] * 13, y = -r[1] * 13;
      return [n, x * Math.cos(roll) - y * Math.sin(roll), x * Math.sin(roll) + y * Math.cos(roll), r[2]];
    }).sort((a, b) => a[3] - b[3]);
    let h = `<circle r="21" fill="none" stroke="currentColor" stroke-width="1.6" stroke-dasharray="0 4.6" stroke-linecap="round" opacity=".5"/>`;
    for (const [n, x, y] of axes) {
      h += `<line x1="0" y1="0" x2="${x.toFixed(1)}" y2="${y.toFixed(1)}" stroke="currentColor" stroke-width="1.8" stroke-dasharray="0 2.8" stroke-linecap="round"/>`;
      h += `<text x="${(x * 1.45).toFixed(1)}" y="${(y * 1.45 + 3.5).toFixed(1)}" font-size="9.5" text-anchor="middle" fill="currentColor" font-family="${MONO}">${n}</text>`;
    }
    h += `<circle r="2" fill="${ACCENT}"/>`;
    compassEl.innerHTML = h;
  }

  /* ---------- floating chrome ---------- */
  function railHTML() {
    const modes = [['point', 'CV'], ['edge', 'Edge'], ['face', 'Face'], ['solid', 'Solid'], ['all', 'All']];
    return `<div class="rail-group">${modes.map(([m, label]) =>
      `<button class="rail-btn" data-act="mode" data-id="${m}" aria-pressed="${state.mode === m}" aria-label="${label} mode" title="${label} mode">${icon(m, 17)}<span>${label}</span></button>`).join('')}</div>
      <div class="rail-sep"></div>
      <button class="rail-btn" data-act="boxMode" aria-pressed="${state.boxMode}" aria-label="Box select" title="Box select">${icon('rect', 17)}<span>Box</span></button>`;
  }

  function tabsHTML() {
    const tabs = [['outliner', 'list', 'Objects'], ['create', 'plus', 'Create'], ['search', 'search', 'Search'], ['snap', 'snap', 'Snap'], ['history', 'clock', 'History']];
    return tabs.map(([id, ic, label]) =>
      `<button class="tab-btn" data-act="tab" data-id="${id}" aria-pressed="${state.panel === id}" aria-label="${label}" title="${label}">${icon(ic, 17)}<span>${label}</span></button>`).join('');
  }

  function statusHTML() {
    if (state.cmd) return '';
    const [title, sub] = selectionInfo();
    return `<i class="status-dot"></i><span class="status-text"><b>${title}</b><span>${sub}</span></span>`;
  }

  function actionsHTML() {
    if (state.cmd || !state.sel.length) return '';
    return suggestions().filter(([, , id]) => id !== 'more').slice(0, 3)
      .map(([label, ic, id], i) => `<button class="act-chip ${i === 0 ? 'lead' : ''}" data-act="run" data-id="${id}">${icon(ic, 15)}<span>${label}</span></button>`).join('');
  }

  function fieldHTML(k) {
    const c = state.cmd;
    if (!c) return '';
    if (c.id === 'measure' && (k === 'a' || k === 'b' || k === 'dist')) {
      const p = k === 'a' ? c.points[0] : k === 'b' ? c.points[1] : null;
      let txt = 'Tap a point';
      if (k === 'dist') txt = c.points.length === 2 ? `${(Math.hypot(c.points[0][0] - c.points[1][0], c.points[0][1] - c.points[1][1], c.points[0][2] - c.points[1][2]) / 10).toFixed(2)} MM` : '—';
      else if (p) txt = `${(p[0] / 10).toFixed(1)}, ${(p[1] / 10).toFixed(1)}, ${(p[2] / 10).toFixed(1)}`;
      return `<div class="field measure"><span class="label">${k === 'a' ? 'Point A' : k === 'b' ? 'Point B' : 'Distance'}</span><span class="value" style="font-size:12px">${txt}</span></div>`;
    }
    const f = FIELDS[k];
    if (!f) return '';
    if (f.kind === 'number') {
      const active = c.active === k;
      const editing = state.edit && state.edit.k === k;
      return `<div class="field number ${active ? 'active' : ''} ${editing ? 'editing' : ''}">
        <div class="field-main">
          <button class="label-btn" data-act="field" data-k="${k}" aria-pressed="${active}"><span class="label">${f.label}</span></button>
          ${editing
            ? `<input class="value-edit" data-edit="${k}" value="${fmt(k, cmdValue(k))}" inputmode="decimal" autocomplete="off" aria-label="${f.label}">`
            : `<button class="value-btn" data-act="edit" data-k="${k}" aria-label="Edit ${f.label}"><span class="value" data-fv="${k}">${fmt(k, cmdValue(k))}</span></button>`}
          <span class="unit">${f.unit || ''}</span>
        </div>
        <div class="stepper">
          <button data-act="step" data-k="${k}" data-v="-1" aria-label="Decrease">${icon('minus', 12)}</button>
          <button data-act="step" data-k="${k}" data-v="1" aria-label="Increase">${icon('plus', 12)}</button>
        </div>
      </div>`;
    }
    if (f.kind === 'seg') {
      const v = c[k];
      return `<div class="field seg"><span class="label">${f.label}</span><div class="seg">${f.options.map(o => `<button data-act="opt" data-k="${k}" data-v="${o}" aria-pressed="${String(v) === o}">${o}</button>`).join('')}</div></div>`;
    }
    if (f.kind === 'toggle') {
      return `<div class="field toggle"><span class="label">${f.label}</span><button class="switch" data-act="toggle" data-k="${k}" role="switch" aria-checked="${!!c[k]}"></button></div>`;
    }
    return '';
  }

  function hudHTML() {
    const c = state.cmd;
    const def = CMD[c.id];
    const [title, sub] = selectionInfo();
    const isChamfer = c.id === 'fillet' && c.d < 0;
    const heading = isChamfer ? 'Chamfer' : def.label;
    const subline = c.id === 'measure' ? 'Tap two snap points'
      : c.id === 'boolean' ? 'Preview only · no second solid'
      : c.id === 'shell' || c.id === 'rotate' ? `Preview only · ${def.label}`
      : `${title} · ${sub}`;
    const canAdd = c.id === 'extrude' || c.id === 'fillet' || c.id === 'shell';
    const fields = c.more ? [...def.fields, ...def.more] : def.fields;
    const hidden = def.more.length;
    const active = c.active;
    const showRuler = active && FIELDS[active] && FIELDS[active].kind === 'number';
    return `<div class="hud-head">
        <button class="hud-icon" data-act="cancel" aria-label="Cancel">${icon('x', 15)}</button>
        <div class="hud-heading"><b>${heading}</b><span>${subline}</span></div>
        ${hidden ? `<button class="hud-add" data-act="more" aria-pressed="${c.more}">${icon(c.more ? 'minus' : 'plus', 13)}${c.more ? 'Less' : 'More'}</button>` : ''}
        ${canAdd ? `<button class="hud-add" data-act="add" aria-pressed="${state.add}">${icon('plus', 13)}Add</button>` : ''}
        <button class="hud-icon ok" data-act="done" aria-label="Apply" ${c.id === 'measure' && c.points.length < 2 ? 'disabled' : ''}>${icon('check', 17)}</button>
      </div>
      <div class="hud-fields">${fields.map(fieldHTML).join('')}</div>
      ${showRuler ? `<div class="ruler" data-ruler tabindex="0" role="slider" aria-label="${FIELDS[active].label}"><div class="labels" data-rlab></div><div class="ticks" data-ticks></div><div class="center"></div></div>` : ''}`;
  }

  function partRow(p, indent) {
    const selPart = selectedPart();
    return `<div class="row" aria-current="${selPart && selPart.id === p.id}">
      ${state.rename === p.id
        ? `<input class="row-edit" data-rename="${p.id}" value="${p.name.replace(/"/g, '&quot;')}" aria-label="Rename ${p.name}">`
        : `<button class="row-name" data-act="pick" data-id="${p.id}" title="Double-click to rename" style="${indent ? 'padding-left:24px' : ''}">
        <span class="nm" style="${p.hidden ? 'opacity:.45;text-decoration:line-through' : ''}">${p.name}</span>
        <span class="kind">${p.instanceOf ? 'INST' : p.type === 'box' ? 'BOX' : 'CYL'}</span>
      </button>`}
      <button class="mini-btn" data-act="rename" data-id="${p.id}" aria-label="Rename ${p.name}">${icon('text', 17)}</button>
      <button class="mini-btn" data-act="hide" data-id="${p.id}" aria-pressed="${!!p.hidden}" aria-label="${p.hidden ? 'Show' : 'Hide'} ${p.name}">${icon(p.hidden ? 'eyeoff' : 'eye', 17)}</button>
      <button class="mini-btn" data-act="lock" data-id="${p.id}" aria-pressed="${!!p.locked}" aria-label="${p.locked ? 'Unlock' : 'Lock'} ${p.name}">${icon('lock', 17)}</button>
    </div>`;
  }

  function outlinerHTML() {
    const parts = state.model;
    const grouped = new Set(state.groups.flatMap(g => g.ids));
    let h = `<div class="section-label"><span>Solids</span><span>${pad(parts.filter(p => !p.hidden).length)}</span></div>`;
    for (const g of state.groups) {
      const gp = g.ids.map(partById).filter(Boolean);
      if (!gp.length) continue;
      const allHidden = gp.every(p => p.hidden);
      const allLocked = gp.every(p => p.locked);
      const current = gp.some(p => state.sel.some(s => s.part === p.id));
      h += `<div class="row group-row" aria-current="${current}">
        <button class="mini-btn ${g.collapsed ? 'collapsed' : ''}" data-act="groupCollapse" data-id="${g.id}" aria-label="${g.collapsed ? 'Expand' : 'Collapse'} ${g.name}">${icon('chev', 17)}</button>
        <button class="row-name" data-act="groupPick" data-id="${g.id}"><span class="nm">${g.name}</span><span class="kind">${gp.length} SOLIDS</span></button>
        <button class="mini-btn" data-act="groupHide" data-id="${g.id}" aria-pressed="${allHidden}" aria-label="${allHidden ? 'Show' : 'Hide'} ${g.name}">${icon(allHidden ? 'eyeoff' : 'eye', 17)}</button>
        <button class="mini-btn" data-act="groupLock" data-id="${g.id}" aria-pressed="${allLocked}" aria-label="${allLocked ? 'Unlock' : 'Lock'} ${g.name}">${icon('lock', 17)}</button>
        <button class="mini-btn" data-act="ungroup" data-id="${g.id}" aria-label="Ungroup ${g.name}">${icon('x', 17)}</button>
      </div>`;
      if (!g.collapsed) for (const p of gp) h += partRow(p, true);
    }
    for (const p of parts) if (!grouped.has(p.id)) h += partRow(p, false);
    h += `<div class="section-label"><span>Measurements</span><span>${pad(state.measurements.length)}</span></div>`;
    if (!state.measurements.length) h += `<div class="empty">No measurements yet. Use Measure and tap two points.</div>`;
    state.measurements.forEach((d, i) => {
      const dist = Math.hypot(d.a[0] - d.b[0], d.a[1] - d.b[1], d.a[2] - d.b[2]) / 10;
      h += `<div class="row"><span class="row-name" style="padding-left:12px"><span class="nm">Distance ${i + 1}</span><span class="kind">${dist.toFixed(2)} MM</span></span></div>`;
    });
    return h;
  }

  function historyHTML() {
    let h = `<div class="section-label"><span>Current</span><span>REV ${pad(state.rev)}</span></div>
      <div class="row"><span class="row-name" style="padding-left:12px"><span class="nm">Now</span><span class="kind">${state.model.filter(p => !p.hidden).length} SOLIDS</span></span></div>
      <div class="section-label"><span>Revisions</span><span>${pad(state.history.length)}</span></div>`;
    if (!state.history.length) h += `<div class="empty">No earlier steps yet. Each edit adds a revision.</div>`;
    else state.history.slice().reverse().forEach((sn, idx) => {
      const i = state.history.length - 1 - idx;
      h += `<button class="row hist-row" data-act="restore" data-id="${i}"><span class="row-name" style="padding-left:12px"><span class="nm">Rev ${pad(sn.rev)}</span><span class="kind">${sn.model.filter(p => !p.hidden).length} SOLIDS · RESTORE</span></span></button>`;
    });
    h += `<div class="hist-foot"><button class="act-chip" data-act="undo" ${state.history.length ? '' : 'disabled'}>${icon('undo', 15)}Undo</button><button class="act-chip" data-act="redo" ${state.future.length ? '' : 'disabled'}>${icon('redo', 15)}Redo</button></div>`;
    return h;
  }

  function createHTML() {
    const groups = [
      ['CREATE', GROUPS.create, [['Box', 'box', 'box'], ['Cylinder', 'cyl', 'cylinder'], ['Sphere', 'sphere', 'na:Sphere'], ['Sketch', 'line', 'sketch']]],
      ['BUILD', GROUPS.build, [['Extrude', 'extrude', 'extrude'], ['Revolve', 'circle', 'na:Revolve'], ['Sweep', 'line', 'na:Sweep'], ['Loft', 'polygon', 'na:Loft']]],
      ['MODIFY', GROUPS.modify, [['Move', 'move', 'move'], ['Fillet', 'fillet', 'fillet'], ['Chamfer', 'fillet', 'chamfer'], ['Boolean', 'boolean', 'boolean']]],
      ['FINISH', GROUPS.finish, [['Shell', 'shell', 'shell'], ['Measure', 'measure', 'measure'], ['Section', 'plane', 'na:Section'], ['Export', 'export', 'export']]]
    ];
    return groups.map(([label, color, tools]) => `<div class="section-label"><span><i class="gdot" style="background:${color}"></i>${label}</span><span>${pad(tools.length)}</span></div>
      <div class="tiles">${tools.map(([name, ic, id]) => `<button class="tile ${id.startsWith('na:') ? 'na' : ''}" data-act="tool" data-id="${id}">${icon(ic, 26)}<span>${name}</span></button>`).join('')}</div>`).join('');
  }

  function searchResultsHTML() {
    const q = state.query.toLowerCase();
    const nq = q.replace(/[^a-z0-9]/g, '');
    const list = PALETTE.filter(([name]) => {
      const n = name.toLowerCase();
      return n.includes(q) || (nq && n.replace(/[^a-z0-9]/g, '').includes(nq));
    });
    if (!list.length) return `<div class="empty">No matching command.</div>`;
    const keyed = { move: 'move', extrude: 'extrude', fillet: 'fillet', rotate: 'rotate', boolean: 'boolean', delete: 'delete', fit: 'fit' };
    return list.map(([name, hint, id]) => {
      const h = keyed[id] ? keyLabel(state.keys[keyed[id]]) : hint;
      return `<button class="cmd-row" data-act="cmd" data-id="${id}"><span>${name}</span>${id.startsWith('na:') ? '<span class="soon">Preview only</span>' : h ? `<span class="hint">${h}</span>` : ''}</button>`;
    }).join('');
  }

  function snapHTML() {
    const seg = (k, opts, cur) => `<div class="seg">${opts.map(o => `<button data-act="snapopt" data-k="${k}" data-v="${o}" aria-pressed="${String(cur) === String(o)}">${o}</button>`).join('')}</div>`;
    return `<div class="snap-group">
      <div class="snap-line"><span>Object snapping</span><button class="switch" data-act="snaptoggle" data-k="snap" role="switch" aria-checked="${state.snap}"></button></div>
      <div class="snap-chips">${Object.keys(state.snaps).map(k => `<button class="chip" data-act="snapkey" data-k="${k}" aria-pressed="${state.snaps[k]}">${k}</button>`).join('')}</div>
    </div>
    <div class="snap-group">
      <div class="snap-line"><span>Grid step</span>${seg('gridStep', [0.1, 0.5, 1, 5], state.gridStep)}</div>
      <div class="snap-line"><span>Units</span>${seg('units', ['mm', 'cm', 'in'], state.units)}</div>
    </div>
    <div class="snap-group">
      <div class="snap-line"><span>Construction plane</span>${seg('plane', ['XY', 'XZ', 'YZ'], state.plane)}</div>
      <div class="snap-line"><span>2D snapping</span><button class="switch" data-act="snaptoggle" data-k="snap2d" role="switch" aria-checked="${state.snap2d}"></button></div>
    </div>`;
  }

  function panelHTML() {
    const p = state.panel;
    if (p === 'help') {
      const rows = [
        ['Orbit', 'Drag the model'], ['Pan', 'Middle drag · two fingers'], ['Zoom', 'Wheel · pinch'],
        ['Select', 'Tap'], ['Add to selection', 'Shift + tap'], ['Selection mode', '1 – 5'],
        ['Move', keyLabel(state.keys.move)], ['Extrude', keyLabel(state.keys.extrude)], ['Fillet', keyLabel(state.keys.fillet)],
        ['Rotate', keyLabel(state.keys.rotate)], ['Boolean', keyLabel(state.keys.boolean)],
        ['Duplicate', 'Shift + D'], ['Delete', keyLabel(state.keys.delete)], ['Fit all', keyLabel(state.keys.fit)],
        ['Focus selection', keyLabel(state.keys.focus)], ['Search', '/ or ⌘K'],
        ['Box select', 'Shift + drag · Box tool'], ['Selection menu', 'Right-click · hold'],
        ['Edge loop', 'Alt + tap'], ['Edge ring', 'Ctrl + Alt + tap'],
        ['Roll view', '[ / ]'], ['Wireframe', 'W'],
        ['Views', 'Num 1 / 3 / 7'], ['Ortho', 'Num 5'], ['Undo / Redo', '⌘Z / ⇧⌘Z'],
        ['Cancel', 'Esc'], ['Apply', 'Enter'], ['Type a value', 'Tap the value']
      ];
      return `<div class="panel">
        <div class="panel-head"><div class="panel-title">Shortcuts</div><div class="panel-sub">GESTURES + KEYS</div><button class="round-btn" data-act="closePanel" aria-label="Close panel">${icon('x', 16)}</button></div>
        <div class="panel-body">${rows.map(([n, k]) => `<div class="key-row"><span>${n}</span><kbd>${k}</kbd></div>`).join('')}
          <div class="section-label"><span>Keys</span><span>TAP TO CHANGE</span></div>
          ${KEY_ACTIONS.map(([id, label]) => `<div class="key-row"><span>${label}</span><button class="key-bind" data-act="bind" data-id="${id}" aria-label="Change ${label} key">${state.listening === id ? 'PRESS…' : keyLabel(state.keys[id])}</button></div>`).join('')}
          <button class="menu-row" data-act="resetKeys">${icon('undo', 17)}Reset keys</button>
        </div>
      </div>`;
    }
    const meta = {
      outliner: ['Objects', `${state.model.length} SOLIDS`],
      create: ['Create', `ON ${state.plane} PLANE`],
      snap: ['Snap & planes', 'OBJECT + GRID'],
      history: ['History', `${state.history.length} STEPS`]
    }[p];
    if (!meta) return '';
    let body = '';
    if (p === 'outliner') body = outlinerHTML();
    if (p === 'create') body = createHTML();
    if (p === 'snap') body = snapHTML();
    if (p === 'history') body = historyHTML();
    return `<div class="panel">
      <div class="panel-head"><div class="panel-title">${meta[0]}</div><div class="panel-sub">${meta[1]}</div><button class="round-btn" data-act="closePanel" aria-label="Close panel">${icon('x', 15)}</button></div>
      <div class="panel-body">${body}</div>
    </div>`;
  }

  function paletteHTML() {
    return `<div class="palette-head">
        ${icon('search', 17)}
        <input data-search placeholder="Search commands" value="${state.query.replace(/"/g, '&quot;')}" aria-label="Search commands">
        <button class="palette-key" data-act="closePanel" aria-label="Close search">Esc</button>
      </div>
      <div class="palette-body search-results">${searchResultsHTML()}</div>`;
  }

  function renderFlyout() {
    const side = state.panel && state.panel !== 'search';
    flyoutEl.classList.toggle('open', !!side);
    flyoutEl.innerHTML = side ? panelHTML() : '';
  }

  function renderPalette() {
    const open = state.panel === 'search';
    paletteEl.classList.toggle('open', open);
    paletteEl.innerHTML = open ? paletteHTML() : '';
    if (open && state.focusSearch) {
      state.focusSearch = false;
      requestAnimationFrame(() => { const i = $('[data-search]'); if (i) { i.focus(); i.select(); } });
    }
  }

  function renderUI() {
    hudEl.innerHTML = state.cmd ? hudHTML() : '';
    hudEl.classList.toggle('on', !!state.cmd);
    statusEl.innerHTML = statusHTML();
    actionsEl.innerHTML = (state.panel || state.cmd) ? '' : actionsHTML();
    railEl.innerHTML = railHTML();
    tabsEl.innerHTML = tabsHTML();
    renderFlyout();
    renderPalette();
    if (state.cmd) updateRuler();
  }

  function updateRuler() {
    const c = state.cmd;
    if (!c) return;
    const k = c.active;
    const f = FIELDS[k];
    const ruler = $('[data-ruler]');
    if (!f || !ruler) return;
    const w = ruler.clientWidth || 358;
    const v = cmdValue(k);
    const px = f.px || 8;
    const lab = f.lab || 10;
    const off = w / 2 - v * px;
    const major = lab * px;
    const minor = major / 5;
    const ticks = $('[data-ticks]', ruler);
    if (ticks) {
      ticks.style.backgroundSize = `${major}px 6px, ${minor}px 6px`;
      ticks.style.backgroundPosition = `${off - major / 2}px 0, ${off - minor / 2}px 14px`;
    }
    const labels = $('[data-rlab]', ruler);
    if (labels) {
      let s = '';
      const v0 = v - w / 2 / px, v1 = v + w / 2 / px;
      for (let t = Math.ceil(v0 / lab) * lab; t <= v1; t += lab) {
        const x = w / 2 + (t - v) * px;
        if (Math.abs(x - w / 2) > 16) s += `<span style="left:${x}px">${+t.toFixed(2)}</span>`;
      }
      labels.innerHTML = s;
    }
  }

  function updateCommandValues() {
    const c = state.cmd;
    if (!c) return;
    for (const k of Object.keys(FIELDS)) {
      const el = $(`[data-fv="${k}"]`);
      if (el) el.textContent = fmt(k, cmdValue(k));
    }
    updateRuler();
  }

  function renderMeta() {
    const solids = state.model.filter(p => !p.hidden).length;
    fileMeta.textContent = `REV ${pad(state.rev)} · ${pad(solids)} SOLIDS`;
  }

  function viewCubeSVG() {
    const CX = 74, CY = 74, R = 42, roll = state.roll || 0;
    const V3 = [
      [-1, -1, -1], [1, -1, -1], [1, -1, 1], [-1, -1, 1],
      [-1, 1, -1], [1, 1, -1], [1, 1, 1], [-1, 1, 1]
    ];
    const V = V3.map(v => {
      const r = rotateVec(v);
      const x = r[0] * R, y = -r[1] * R;
      return [CX + x * Math.cos(roll) - y * Math.sin(roll), CY + x * Math.sin(roll) + y * Math.cos(roll), r[2]];
    });
    const ink = state.theme === 'paper' ? '20,20,19' : '235,234,228';
    const light = [-.35, .8, .45], lm = Math.hypot(...light);
    const faces = [
      { n: [0, 1, 0], i: [4, 5, 6, 7], name: 'TOP' },
      { n: [0, -1, 0], i: [0, 1, 2, 3], name: 'BOTTOM' },
      { n: [0, 0, 1], i: [3, 2, 6, 7], name: 'FRONT' },
      { n: [0, 0, -1], i: [0, 1, 5, 4], name: 'BACK' },
      { n: [1, 0, 0], i: [1, 2, 6, 5], name: 'RIGHT' },
      { n: [-1, 0, 0], i: [0, 3, 7, 4], name: 'LEFT' }
    ];
    const vis = faces.map(f => {
      const rn = rotateVec(f.n), pts = f.i.map(i => V[i]);
      let depth = 0; for (const p of pts) depth += p[2];
      return { ...f, rn, pts, depth: depth / pts.length };
    }).filter(f => f.rn[2] > .01).sort((a, b) => a.depth - b.depth);
    let out = `<svg class="view-cube" viewBox="0 0 148 148" width="148" height="148" role="group" aria-label="View cube">`;
    for (const f of vis) {
      const pitch = Math.asin(clamp(f.n[1], -1, 1));
      const yaw = Math.atan2(-f.n[0], f.n[2]);
      const shade = .035 + .15 * Math.max(0, (f.n[0] * light[0] + f.n[1] * light[1] + f.n[2] * light[2]) / lm);
      const poly = f.pts.map(p => `${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(' ');
      const cx = f.pts.reduce((a, p) => a + p[0] / 4, 0);
      const cy = f.pts.reduce((a, p) => a + p[1] / 4, 0);
      out += `<polygon class="cube-face" data-act="cube" data-name="${f.name}" data-yaw="${yaw.toFixed(3)}" data-pitch="${clamp(pitch, -1.45, 1.45).toFixed(3)}" points="${poly}" fill="rgba(${ink},${shade.toFixed(3)})" stroke="rgba(${ink},.38)" stroke-width="1"/>`;
      out += `<text x="${cx.toFixed(1)}" y="${(cy + 2.5).toFixed(1)}" font-size="7" font-family="${MONO}" text-anchor="middle" fill="rgba(${ink},.6)" pointer-events="none">${f.name}</text>`;
    }
    const edges = new Map();
    for (const f of vis) {
      for (let k = 0; k < 4; k++) {
        const a = f.i[k], d = f.i[(k + 1) % 4], key = a < d ? `${a}-${d}` : `${d}-${a}`;
        if (!edges.has(key)) edges.set(key, { a, d, ns: [] });
        edges.get(key).ns.push(f.n);
      }
    }
    for (const e of edges.values()) {
      const n = e.ns.reduce((s, v) => [s[0] + v[0], s[1] + v[1], s[2] + v[2]], [0, 0, 0]);
      const len = Math.hypot(...n);
      if (!len) continue;
      const A = V[e.a], B = V[e.d];
      const pitch = Math.asin(clamp(n[1] / len, -1, 1));
      const yaw = Math.atan2(-n[0], n[2]);
      out += `<line x1="${A[0].toFixed(1)}" y1="${A[1].toFixed(1)}" x2="${B[0].toFixed(1)}" y2="${B[1].toFixed(1)}" stroke="rgba(${ink},.3)" stroke-width="1" pointer-events="none"/>`;
      out += `<line class="cube-hit" data-act="cube" data-name="EDGE" data-yaw="${yaw.toFixed(3)}" data-pitch="${clamp(pitch, -1.45, 1.45).toFixed(3)}" x1="${A[0].toFixed(1)}" y1="${A[1].toFixed(1)}" x2="${B[0].toFixed(1)}" y2="${B[1].toFixed(1)}" stroke="rgba(0,0,0,0)" stroke-width="9" stroke-linecap="round" pointer-events="stroke"/>`;
    }
    const corners = new Set();
    for (const f of vis) for (const i of f.i) corners.add(i);
    for (const i of corners) {
      const p = V[i];
      const pitch = Math.asin(clamp(V3[i][1] / Math.sqrt(3), -1, 1));
      const yaw = Math.atan2(-V3[i][0], V3[i][2]);
      out += `<circle cx="${p[0].toFixed(1)}" cy="${p[1].toFixed(1)}" r="2.3" fill="rgba(${ink},.55)" pointer-events="none"/>`;
      out += `<circle class="cube-corner" data-act="cube" data-name="CORNER" data-yaw="${yaw.toFixed(3)}" data-pitch="${clamp(pitch, -1.45, 1.45).toFixed(3)}" cx="${p[0].toFixed(1)}" cy="${p[1].toFixed(1)}" r="7" fill="rgba(0,0,0,0)" pointer-events="all"/>`;
    }
    return out + '</svg>';
  }

  function renderPopover() {
    fileBtn.setAttribute('aria-expanded', String(state.pop === 'file'));
    appBtn.setAttribute('aria-expanded', String(state.pop === 'work'));
    viewBtn.setAttribute('aria-expanded', String(state.pop === 'view'));
    if (!state.pop) {
      popover.className = 'popover';
      popover.innerHTML = '';
      return;
    }
    if (state.pop === 'file') {
      popover.className = 'popover open';
      popover.innerHTML = `<div class="pop-head"><b>Bracket v4</b>ON DEVICE · REV ${pad(state.rev)}</div>
        <button class="menu-row" data-act="file" data-id="new">${icon('file', 17)}New sheet<span class="hint">⌘N</span></button>
        <button class="menu-row" data-act="file" data-id="open">${icon('folder', 17)}Open<span class="hint">⌘O</span></button>
        <button class="menu-row" data-act="file" data-id="save">${icon('save', 17)}Save<span class="hint">⌘S</span></button>
        <hr>
        <button class="menu-row" data-act="file" data-id="obj">${icon('export', 17)}Export OBJ<span class="hint">.OBJ</span></button>
        <button class="menu-row" data-act="file" data-id="step">${icon('export', 17)}Export STEP<span class="hint">.STEP</span></button>
        <button class="menu-row" data-act="file" data-id="share">${icon('share', 17)}Share<span class="hint">LINK</span></button>`;
      return;
    }
    if (state.pop === 'work') {
      popover.className = 'popover work open';
      popover.innerHTML = `<div class="pop-head"><b>Workspace</b>APPEARANCE + HELP</div>
        <div class="theme-row"><span>Appearance</span><div class="seg"><button data-act="theme" data-id="paper" aria-pressed="${state.theme === 'paper'}">Paper</button><button data-act="theme" data-id="ink" aria-pressed="${state.theme === 'ink'}">Ink</button></div></div>
        <button class="menu-row" data-act="tab" data-id="outliner">${icon('list', 17)}Objects<span class="hint">TAB</span></button>
        <button class="menu-row" data-act="tab" data-id="snap">${icon('snap', 17)}Snap & planes</button>
        <button class="menu-row" data-act="help">${icon('view', 17)}Shortcuts<span class="hint">?</span></button>
        <hr>
        <button class="menu-row" data-act="fit">${icon('all', 17)}Fit all<span class="hint">${keyLabel(state.keys.fit)}</span></button>
        <button class="menu-row" data-act="reset">${icon('undo', 17)}Reset sheet</button>`;
      return;
    }
    popover.className = 'popover view open';
    const views = ['ISO', 'TOP', 'FRONT', 'RIGHT'];
    popover.innerHTML = `<div class="cube-wrap">${viewCubeSVG()}</div>
      <div class="views">${views.map(v => `<button data-act="view" data-id="${v}" aria-pressed="${state.view === v}">${v}</button>`).join('')}</div>
      <button class="menu-row" data-act="fit">${icon('all', 17)}Fit all<span class="hint">${keyLabel(state.keys.fit)}</span></button>
      <hr>
      <button class="menu-row" data-act="toggleView" data-k="ortho">${icon('box', 17)}Orthographic<span class="switch sm" aria-checked="${state.ortho}" style="pointer-events:none"></span></button>
      <button class="menu-row" data-act="toggleView" data-k="xray">${icon('face', 17)}X-ray<span class="switch sm" aria-checked="${state.xray}" style="pointer-events:none"></span></button>
      <button class="menu-row" data-act="toggleView" data-k="wire">${icon('line', 17)}Wireframe<span class="switch sm" aria-checked="${state.wire}" style="pointer-events:none"></span></button>
      <button class="menu-row" data-act="toggleView" data-k="grid">${icon('snap', 17)}Grid & overlays<span class="switch sm" aria-checked="${state.grid}" style="pointer-events:none"></span></button>
      <div class="roll-row"><span>Roll</span><div class="seg"><button data-act="roll" data-v="-90">−90°</button><button data-act="roll" data-v="90">+90°</button></div></div>`;
  }

  function updateUndoRedo() {
    undoBtn.disabled = !state.history.length && !state.cmd;
    redoBtn.disabled = !state.future.length;
  }

  function updateViewLabel() {
    viewLabel.textContent = state.view;
  }

  function showToast(msg) {
    state.toast = msg;
    toastEl.textContent = msg;
    toastEl.classList.add('on');
    clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => {
      state.toast = '';
      toastEl.classList.remove('on');
    }, 2400);
  }

  function render() {
    draw();
    renderUI();
    renderMeta();
    drawCompass();
    renderPopover();
    renderRadial();
    updateUndoRedo();
    updateViewLabel();
  }

  /* ---------- views ---------- */
  function setView(name) {
    const v = VIEWS[name];
    if (!v) return;
    state.view = name;
    state.yaw = v.yaw;
    state.pitch = v.pitch;
    state.roll = 0;
    state.zoom = defaultZoom();
    state.zoomManual = false;
    state.pan = [0, 0];
    state.pop = null;
    render();
  }

  function setOrientation(yaw, pitch, label) {
    state.yaw = yaw;
    state.pitch = clamp(pitch, -1.45, 1.45);
    state.roll = 0;
    state.view = label || 'FREE';
    state.pop = null;
    render();
  }

  function rollCamera(deg) {
    state.roll = (state.roll || 0) + deg * Math.PI / 180;
    if (state.roll > Math.PI) state.roll -= Math.PI * 2;
    if (state.roll <= -Math.PI) state.roll += Math.PI * 2;
    showToast(`ROLL ${Math.round(state.roll * 180 / Math.PI)}°`);
    render();
  }

  function fitAll() {
    state.zoom = defaultZoom();
    state.zoomManual = false;
    state.pan = [0, 0];
    state.roll = 0;
    state.view = 'ISO';
    state.yaw = VIEWS.ISO.yaw;
    state.pitch = VIEWS.ISO.pitch;
    state.pop = null;
    showToast('FIT ALL');
    render();
  }

  const DRAFT_KEY = 'formia-pocket-cad-v1';

  function setMode(m) {
    if (state.cmd) cancelCmd();
    state.mode = m;
    state.sel = [];
    state.add = false;
    state.edit = null;
    render();
  }

  function selectAll() {
    if (state.cmd) cancelCmd();
    if (state.mode === 'face') {
      state.sel = buildFaces().filter(f => !f.part.hidden).map(f => ({ type: 'face', part: f.part.id, key: f.key }));
    } else if (state.mode === 'solid' || state.mode === 'all') {
      state.sel = state.model.filter(p => !p.hidden).map(p => ({ type: 'solid', part: p.id }));
    } else {
      showToast('SELECT ALL — FACE OR SOLID MODE');
      return;
    }
    showToast(`${state.sel.length} SELECTED`);
    render();
  }

  function invertSelection() {
    if (state.mode === 'face') {
      const cur = new Set(state.sel.map(s => `${s.part}:${s.key}`));
      state.sel = buildFaces().filter(f => !f.part.hidden && !cur.has(`${f.part.id}:${f.key}`))
        .map(f => ({ type: 'face', part: f.part.id, key: f.key }));
    } else if (state.mode === 'solid' || state.mode === 'all') {
      const cur = new Set(state.sel.map(s => s.part));
      state.sel = state.model.filter(p => !p.hidden && !cur.has(p.id)).map(p => ({ type: 'solid', part: p.id }));
    } else {
      showToast('INVERT — FACE OR SOLID MODE');
      return;
    }
    showToast(`${state.sel.length} SELECTED`);
    render();
  }

  function focusSelection() {
    if (!state.sel.length) { showToast('SELECT SOMETHING FIRST'); return; }
    const ids = [...new Set(state.sel.map(s => s.part))];
    const parts = state.model.filter(p => ids.includes(p.id));
    if (!parts.length) return;
    let cx = 0, cy = 0, cz = 0;
    for (const p of parts) { cx += p.c[0]; cy += p.c[1]; cz += p.c[2]; }
    cx /= parts.length; cy /= parts.length; cz /= parts.length;
    const q = project([cx, cy, cz]);
    state.pan[0] += CX - q[0];
    state.pan[1] += CY - q[1];
    showToast('FOCUSED');
    draw();
    drawCompass();
  }

  function saveDraft() {
    try {
      localStorage.setItem(DRAFT_KEY, JSON.stringify({
        model: state.model, measurements: state.measurements, rev: state.rev, nextId: state.nextId,
        groups: state.groups, nextGroup: state.nextGroup, wire: state.wire,
        view: state.view, yaw: state.yaw, pitch: state.pitch, roll: state.roll, zoom: state.zoom, pan: state.pan, theme: state.theme
      }));
      showToast('SAVED ON DEVICE');
    } catch (err) {
      showToast('SAVE FAILED — STORAGE BLOCKED');
    }
    render();
  }

  function openDraft() {
    let d = null;
    try { d = JSON.parse(localStorage.getItem(DRAFT_KEY) || 'null'); } catch (err) { d = null; }
    if (!d || !Array.isArray(d.model)) { showToast('NO SAVED DRAFT'); render(); return; }
    pushHistory();
    state.model = d.model;
    state.measurements = d.measurements || [];
    state.groups = Array.isArray(d.groups) ? d.groups : [];
    state.nextGroup = d.nextGroup || 1;
    state.wire = !!d.wire;
    state.rev = d.rev == null ? 4 : d.rev;
    state.nextId = d.nextId || 1;
    state.view = d.view || 'ISO';
    state.yaw = d.yaw == null ? VIEWS.ISO.yaw : d.yaw;
    state.pitch = d.pitch == null ? VIEWS.ISO.pitch : d.pitch;
    state.roll = d.roll || 0;
    state.zoom = d.zoom || defaultZoom();
    state.zoomManual = true;
    state.pan = Array.isArray(d.pan) ? d.pan : [0, 0];
    state.sel = [];
    state.cmd = null;
    state.panel = null;
    state.edit = null;
    if (d.theme === 'paper' || d.theme === 'ink') {
      state.theme = d.theme;
      phone.dataset.theme = d.theme;
      dotPattern = null;
    }
    showToast('OPENED SAVED DRAFT');
    render();
  }

  function objText() {
    const vmap = new Map(), verts = [], faces = [];
    const vi = p => {
      const key = p.map(v => v.toFixed(3)).join(',');
      let i = vmap.get(key);
      if (i === undefined) { i = verts.length; vmap.set(key, i); verts.push(p); }
      return i + 1;
    };
    for (const f of buildFaces()) faces.push(f.pts.map(vi));
    for (const p of state.model) {
      if (p.hidden) continue;
      const f = p.type === 'cyl'
        ? Math.min(p.fillet || 0, p.r - 2, p.h / 2 - 2)
        : Math.min(p.fillet || 0, p.s[0] / 2 - 1, p.s[2] / 2 - 1, p.s[1] / 2 - 1);
      if (!(f > 0)) continue;
      const steps = 6, loops = [];
      for (let j = 0; j <= steps; j++) loops.push(rimLoop(p, f, j / steps));
      for (let j = 0; j < steps; j++) {
        const A = loops[j], B = loops[j + 1], n = A.length;
        for (let i = 0; i < n; i++) faces.push([vi(A[i]), vi(A[(i + 1) % n]), vi(B[(i + 1) % n]), vi(B[i])]);
      }
    }
    return [
      '# Formia Pocket CAD',
      ...verts.map(v => `v ${(v[0] / 10).toFixed(3)} ${(v[1] / 10).toFixed(3)} ${(v[2] / 10).toFixed(3)}`),
      ...faces.map(f => `f ${f.join(' ')}`)
    ].join('\n') + '\n';
  }

  function exportOBJ() {
    const blob = new Blob([objText()], { type: 'text/plain' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'bracket-v4.obj';
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1500);
    showToast('OBJ EXPORTED — 1 FILE');
    render();
  }

  function startRename(id) {
    if (!partById(id)) return;
    state.rename = id;
    render();
    requestAnimationFrame(() => { const i = $('[data-rename]'); if (i) { i.focus(); i.select(); } });
  }

  function endRename(commit) {
    const id = state.rename;
    if (!id) return;
    const input = $('[data-rename]');
    const name = input ? input.value.trim() : '';
    state.rename = null;
    if (commit && name) {
      const p = partById(id);
      if (p) p.name = name.slice(0, 40);
    }
    render();
  }

  function openHelp() {
    if (state.cmd) cancelCmd();
    if (state.menu) closeMenu();
    if (state.radial) closeRadial();
    state.panel = 'help';
    state.pop = null;
    state.edit = null;
    render();
  }

  function closeMenu() {
    if (!state.menu) return;
    state.menu = null;
    renderMenu();
    draw();
  }

  function menuRows() {
    const hit = state.menu && state.menu.hit;
    const part = hit && hit.part ? partById(hit.part) : null;
    const hasFace = state.sel.some(s => s.type === 'face');
    const hasEdge = state.sel.some(s => s.type === 'edge');
    const hasSolid = state.sel.some(s => s.type === 'solid');
    const hasInstance = state.sel.some(s => { const p = partById(s.part); return p && p.instanceOf; });
    const anySel = state.sel.length > 0;
    const anyHidden = state.model.some(p => p.hidden);
    if (!part) return [
      ['selectAll', 'Select all', 'all', true],
      ['fitAll', 'Fit all', 'box', true],
      ['showAll', 'Show all', 'eye', anyHidden],
      ['keys', 'Shortcuts', 'view', true]
    ];
    return [
      ['loop', 'Edge loop', 'circle', hasEdge],
      ['ring', 'Edge ring', 'all', hasEdge],
      ['parallel', 'Parallel faces', 'face', hasFace],
      ['faces', 'All faces', 'face', !hasFace],
      ['group', 'Group selection', 'list', selectedIds().length > 1],
      ['instance', 'Instance', 'link', hasSolid],
      ['unique', 'Make unique', 'link', hasInstance],
      ['isolate', 'Isolate', 'all', anySel],
      ['hide', 'Hide', 'eyeoff', true],
      ['showAll', 'Show all', 'eye', anyHidden],
      ['duplicate', 'Duplicate', 'plus', true],
      ['delete', 'Delete', 'x', true],
      ['measure', 'Measure', 'measure', true]
    ];
  }

  function renderMenu() {
    if (!state.menu) {
      ctxMenu.className = 'ctx-menu';
      ctxMenu.innerHTML = '';
      return;
    }
    const hit = state.menu.hit;
    const part = hit && hit.part ? partById(hit.part) : null;
    const title = part ? part.name : 'Canvas';
    const sub = hit ? hit.type.toUpperCase() : 'NO SELECTION';
    ctxMenu.className = 'ctx-menu open';
    ctxMenu.innerHTML = `<div class="ctx-head"><b>${title}</b><span>${sub}</span></div>` +
      menuRows().map(([id, label, ic, on]) => `<button class="menu-row" data-act="menu" data-id="${id}" ${on ? '' : 'disabled'}>${icon(ic, 17)}${label}</button>`).join('');
    ctxMenu.style.left = `${clamp(state.menu.x + 10, 8, CW - 232)}px`;
    ctxMenu.style.top = `${clamp(state.menu.y - 10, 96, CH - ctxMenu.offsetHeight - 12)}px`;
    requestAnimationFrame(() => {
      if (!state.menu) return;
      ctxMenu.style.top = `${clamp(state.menu.y - 10, 96, CH - ctxMenu.offsetHeight - 12)}px`;
    });
  }

  function openMenu(x, y, hit) {
    state.menu = { x, y, hit };
    state.radial = null;
    state.pop = null;
    state.hover = null;
    render();
    renderMenu();
  }

  function radialItems(hit) {
    const part = hit && hit.part ? partById(hit.part) : null;
    const hasFace = state.sel.some(s => s.type === 'face');
    const hasEdge = state.sel.some(s => s.type === 'edge');
    const anyHidden = state.model.some(p => p.hidden);
    if (!part) return [
      ['selectAll', 'Select all', 'all'], ['fitAll', 'Fit all', 'box'],
      ['showAll', 'Show all', 'eye', anyHidden], ['keys', 'Keys', 'view']
    ];
    const items = [];
    if (hasEdge) items.push(['loop', 'Loop', 'circle'], ['ring', 'Ring', 'all']);
    else if (hasFace) items.push(['parallel', 'Parallel', 'face'], ['faces', 'All faces', 'face']);
    else items.push(['faces', 'All faces', 'face']);
    items.push(['isolate', 'Isolate', 'all'], ['hide', 'Hide', 'eyeoff'], ['duplicate', 'Copy', 'plus'], ['delete', 'Delete', 'x'], ['measure', 'Measure', 'measure']);
    return items.slice(0, 8);
  }

  function renderRadial() {
    if (!state.radial) {
      radialEl.className = 'radial';
      radialEl.innerHTML = '';
      return;
    }
    const items = radialItems(state.radial.hit);
    const n = items.length;
    const cx = clamp(state.radial.x, 118, CW - 118), cy = clamp(state.radial.y, 118, CH - 118);
    radialEl.className = 'radial open';
    radialEl.style.left = `${cx - 110}px`;
    radialEl.style.top = `${cy - 110}px`;
    const part = state.radial.hit && state.radial.hit.part ? partById(state.radial.hit.part) : null;
    radialEl.innerHTML = `<div class="radial-core"><span>${part ? part.name : 'MENU'}</span></div>` +
      items.map(([id, label, ic, on], i) => {
        const a = -Math.PI / 2 + i * 2 * Math.PI / n;
        const x = 110 + Math.cos(a) * 78 - 32, y = 110 + Math.sin(a) * 78 - 32;
        return `<button class="radial-btn" data-act="menu" data-id="${id}" style="left:${x.toFixed(1)}px;top:${y.toFixed(1)}px" ${on === false ? 'disabled' : ''}>${icon(ic, 18)}<span>${label}</span></button>`;
      }).join('');
  }

  function openRadial(x, y, hit) {
    state.radial = { x, y, hit };
    state.menu = null;
    state.pop = null;
    state.hover = null;
    render();
  }

  function closeRadial() {
    if (!state.radial) return;
    state.radial = null;
    renderRadial();
    draw();
  }

  function selectParallelFaces() {
    const picked = state.sel.filter(s => s.type === 'face');
    if (!picked.length) { showToast('SELECT A FACE FIRST'); return; }
    const all = buildFaces(), out = [...state.sel];
    const have = new Set(out.map(s => `${s.part}:${s.key}`));
    for (const s of picked) {
      const src = all.find(f => f.part.id === s.part && f.key === s.key);
      if (!src) continue;
      for (const f of all) {
        if (f.part.hidden) continue;
        const d = src.n[0] * f.n[0] + src.n[1] * f.n[1] + src.n[2] * f.n[2];
        const k = `${f.part.id}:${f.key}`;
        if (d > .999 && !have.has(k)) { have.add(k); out.push({ type: 'face', part: f.part.id, key: f.key }); }
      }
    }
    state.mode = 'face';
    state.sel = out;
    showToast(`${out.length} FACES`);
    render();
  }

  function selectAllFacesOfSelection() {
    const ids = new Set(state.sel.map(s => s.part));
    const out = buildFaces().filter(f => ids.has(f.part.id) && !f.part.hidden).map(f => ({ type: 'face', part: f.part.id, key: f.key }));
    if (!out.length) { showToast('NO FACES'); return; }
    state.mode = 'face';
    state.sel = out;
    showToast(`${out.length} FACES`);
    render();
  }

  function isolateSelection() {
    const ids = new Set(state.sel.map(s => s.part));
    if (!ids.size) { showToast('SELECT SOMETHING FIRST'); return; }
    pushHistory();
    for (const p of state.model) p.hidden = !ids.has(p.id);
    state.rev++;
    showToast(`ISOLATED ${ids.size}`);
    render();
  }

  function hideSelection() {
    const ids = new Set(state.sel.map(s => s.part));
    if (!ids.size) { showToast('SELECT SOMETHING FIRST'); return; }
    pushHistory();
    for (const p of state.model) if (ids.has(p.id)) p.hidden = true;
    state.sel = state.sel.filter(s => !ids.has(s.part));
    state.rev++;
    showToast('HIDDEN');
    render();
  }

  function showAll() {
    if (!state.model.some(p => p.hidden)) { showToast('NOTHING IS HIDDEN'); return; }
    pushHistory();
    for (const p of state.model) p.hidden = false;
    state.rev++;
    showToast('ALL SHOWN');
    render();
  }

  function toggleView(k) {
    state[k] = !state[k];
    const label = k === 'ortho' ? 'ORTHOGRAPHIC' : k === 'xray' ? 'X-RAY' : k === 'wire' ? 'WIREFRAME' : 'GRID';
    showToast(`${label} ${state[k] ? 'ON' : 'OFF'}`);
    render();
  }

  function fileAction(id) {
    state.pop = null;
    if (id === 'new') { resetModel(); return; }
    if (id === 'open') { openDraft(); return; }
    if (id === 'save') { saveDraft(); return; }
    if (id === 'step') { showToast('STEP EXPORT — NEEDS THE APP KERNEL'); render(); return; }
    if (id === 'obj') { exportOBJ(); return; }
    if (id === 'share') { showToast('SHARE LINK — APP STAGE'); render(); return; }
    if (id === 'keys') { openHelp(); return; }
    if (id === 'prefs') { state.panel = 'snap'; state.focusSearch = false; showToast('PREFERENCES'); render(); return; }
    showToast(`${id.toUpperCase()} — PREVIEW ONLY`);
    render();
  }

  function runPalette(id) {
    if (!id) return;
    if (id.startsWith('na:')) { showToast(`${id.slice(3).toUpperCase()} — PREVIEW ONLY`); return; }
    if (id === 'delete') { deleteSelected(); return; }
    if (id === 'duplicate') { duplicateSelected(); return; }
    if (id === 'box' || id === 'cylinder') { addPart(id); return; }
    if (id === 'ortho' || id === 'xray' || id === 'wire') { toggleView(id); return; }
    if (id === 'fit') { fitAll(); return; }
    startCmd(id);
  }

  function runChip(id) {
    if (id === 'more') { state.panel = 'search'; state.query = ''; state.focusSearch = true; render(); return; }
    if (id === 'sketch') { showToast('SKETCH — PREVIEW ONLY'); return; }
    if (id === 'cplane') { showToast('CPLANE — SELECT A FACE FIRST'); return; }
    if (id === 'chamfer') { startCmd('fillet', { d: -1.5 }); return; }
    if (id === 'duplicate') { duplicateSelected(); return; }
    if (id === 'export') { exportOBJ(); return; }
    if (id === 'box' || id === 'cylinder') { addPart(id); return; }
    startCmd(id);
  }

  /* ---------- events ---------- */
  function localPoint(e) {
    const r = canvas.getBoundingClientRect();
    return [(e.clientX - r.left) * CW / r.width, (e.clientY - r.top) * CH / r.height];
  }

  function onPointerDown(e) {
    if (e.target !== canvas) return;
    if (state.listening) state.listening = null;
    canvas.setPointerCapture(e.pointerId);
    const [x, y] = localPoint(e);
    state.pointers.set(e.pointerId, { x, y });
    state.hover = null;
    if (state.menu) closeMenu();
    if (state.radial) closeRadial();
    if (state.pop) { state.pop = null; renderPopover(); }
    clearTimeout(state.pressTimer);
    state.suppressTap = false;
    state.pressPoint = [x, y];
    if (e.pointerType !== 'mouse' && state.pointers.size === 1) {
      state.pressTimer = setTimeout(() => {
        if (!state.pointers.size) return;
        const [mx, my] = state.pressPoint || [x, y];
        const hit = pick(mx, my);
        state.sel = hit ? [hit] : [];
        state.drag = null;
        state.suppressTap = true;
        openRadial(mx, my, hit);
      }, 550);
    }
    if (state.pointers.size === 1 && e.button === 1) {
      e.preventDefault();
      state.panDrag = { x0: x, y0: y, pan: [...state.pan] };
      state.drag = null;
      return;
    }
    if (state.pointers.size === 1 && e.button === 2) {
      state.drag = null;
      return;
    }
    if (state.pointers.size === 1 && (e.shiftKey || state.boxMode)) {
      clearTimeout(state.pressTimer);
      state.pressTimer = 0;
      state.boxSel = { x0: x, y0: y, x1: x, y1: y, add: e.shiftKey };
      state.drag = null;
      draw();
      return;
    }
    if (state.pointers.size === 1 && state.cmd && state.cmd.id === 'move' && state.handles.length) {
      const hit = state.handles.find(h => segDist([x, y], [h.ax0, h.ay0], [h.x, h.y]) < 14);
      if (hit) {
        state.cmd.axis = hit.ax;
        state.gizmoDrag = { start: [x, y], value: cmdValue('d'), dir: hit.dir, scale: hit.scale };
        render();
        return;
      }
    }
    if (state.pointers.size === 1 && state.handle && Math.hypot(x - state.handle.x, y - state.handle.y) < 28) {
      state.handleDrag = { startY: y, startValue: state.handle.value };
      return;
    }
    if (state.pointers.size === 1) {
      state.drag = { x0: x, y0: y, yaw: state.yaw, pitch: state.pitch, moved: false };
    } else if (state.pointers.size === 2) {
      const pts = [...state.pointers.values()];
      state.pinch = {
        d: Math.hypot(pts[0].x - pts[1].x, pts[0].y - pts[1].y),
        m: [(pts[0].x + pts[1].x) / 2, (pts[0].y + pts[1].y) / 2],
        zoom: state.zoom,
        pan: [...state.pan]
      };
      state.drag = null;
      state.handleDrag = null;
    }
  }

  function onPointerMove(e) {
    const [x, y] = localPoint(e);
    if (state.pressTimer && state.pressPoint && Math.abs(x - state.pressPoint[0]) + Math.abs(y - state.pressPoint[1]) > 6) {
      clearTimeout(state.pressTimer);
      state.pressTimer = 0;
    }
    if (!state.pointers.has(e.pointerId)) {
      if (state.drag || state.pinch || state.panDrag || state.gizmoDrag || state.edit) return;
      updateHover(x, y);
      return;
    }
    state.pointers.set(e.pointerId, { x, y });
    if (state.boxSel) {
      state.boxSel.x1 = x;
      state.boxSel.y1 = y;
      draw();
      return;
    }
    if (state.gizmoDrag && state.cmd) {
      const g = state.gizmoDrag;
      const along = (x - g.start[0]) * g.dir[0] + (y - g.start[1]) * g.dir[1];
      const raw = g.value + along / (g.scale || 1);
      setCmdValue('d', clamp(Math.round(raw / state.gridStep) * state.gridStep, -60, 80));
      applyPreview();
      draw();
      updateCommandValues();
      return;
    }
    if (state.panDrag) {
      state.pan = [state.panDrag.pan[0] + x - state.panDrag.x0, state.panDrag.pan[1] + y - state.panDrag.y0];
      draw();
      drawCompass();
      return;
    }
    if (state.handleDrag && state.cmd) {
      const dy = y - state.handleDrag.startY;
      const raw = state.handleDrag.startValue - dy / 2.2;
      const v = Math.round(raw / state.gridStep) * state.gridStep;
      setCmdValue('d', clamp(v, -60, 80));
      applyPreview();
      draw();
      updateCommandValues();
      return;
    }
    if (state.pinch && state.pointers.size === 2) {
      const pts = [...state.pointers.values()];
      const d = Math.hypot(pts[0].x - pts[1].x, pts[0].y - pts[1].y);
      const m = [(pts[0].x + pts[1].x) / 2, (pts[0].y + pts[1].y) / 2];
      state.zoom = clamp(state.pinch.zoom * d / state.pinch.d, .6, 2.2);
      state.zoomManual = true;
      state.pan = [state.pinch.pan[0] + m[0] - state.pinch.m[0], state.pinch.pan[1] + m[1] - state.pinch.m[1]];
      state.pinched = true;
      draw();
      drawCompass();
      return;
    }
    if (!state.drag) return;
    const dx = x - state.drag.x0, dy = y - state.drag.y0;
    if (Math.abs(dx) + Math.abs(dy) > 6) state.drag.moved = true;
    if (state.drag.moved) {
      state.view = 'FREE';
      state.yaw = state.drag.yaw + dx * .01;
      state.pitch = clamp(state.drag.pitch + dy * .008, -.2, 1.5);
      draw();
      drawCompass();
      updateViewLabel();
    }
  }

  function onPointerUp(e) {
    if (!state.pointers.has(e.pointerId)) return;
    const [x, y] = localPoint(e);
    const wasDrag = state.drag && state.drag.moved;
    const wasGizmo = !!state.gizmoDrag;
    const wasPan = !!state.panDrag;
    clearTimeout(state.pressTimer);
    state.pressTimer = 0;
    if (e.type === 'pointercancel') state.boxSel = null;
    const wasBox = !!state.boxSel;
    const suppressed = state.suppressTap;
    state.suppressTap = false;
    state.pointers.delete(e.pointerId);
    if (state.pointers.size < 2) state.pinch = null;
    if (!state.pointers.size) {
      if (wasBox) {
        const b = state.boxSel;
        state.boxSel = null;
        state.drag = null;
        state.handleDrag = null;
        state.gizmoDrag = null;
        state.panDrag = null;
        state.pinched = false;
        if (Math.abs(b.x1 - b.x0) < 8 && Math.abs(b.y1 - b.y0) < 8) tap(b.x0, b.y0, b.add);
        else applyBoxSelect(b, b.add);
        return;
      }
      if (!suppressed && !state.handleDrag && !wasGizmo && !wasPan && !wasDrag && !state.pinched && e.type === 'pointerup' && e.button !== 2) tap(x, y, e.shiftKey, e.altKey, e.ctrlKey);
      state.drag = null;
      state.handleDrag = null;
      state.gizmoDrag = null;
      state.panDrag = null;
      state.pinched = false;
    }
  }

  function onWheel(e) {
    e.preventDefault();
    const r = canvas.getBoundingClientRect();
    const cx = (e.clientX - r.left) * CW / r.width;
    const cy = (e.clientY - r.top) * CH / r.height;
    const old = state.zoom;
    const next = clamp(old * Math.exp(-e.deltaY * .0015), .6, 2.2);
    if (next === old) return;
    const k = next / old;
    state.pan = [
      cx - CX - (cx - CX - state.pan[0]) * k,
      cy - CY - (cy - CY - state.pan[1]) * k
    ];
    state.zoom = next;
    state.zoomManual = true;
    draw();
    drawCompass();
  }

  function onRulerDown(e) {
    const r = e.target.closest('[data-ruler]');
    if (!r || !state.cmd) return;
    r.setPointerCapture(e.pointerId);
    const k = state.cmd.active;
    const f = FIELDS[k];
    if (!f) return;
    const startX = e.clientX;
    const startValue = cmdValue(k);
    const px = f.px || 8;
    state.rulerDrag = { k, startX, startValue, px };
    const move = (ev) => {
      if (!state.cmd) return;
      const raw = startValue - (ev.clientX - startX) / px;
      const v = Math.round(raw / state.gridStep) * state.gridStep;
      setCmdValue(k, clamp(v, f.min, f.max));
      applyPreview();
      draw();
      updateCommandValues();
    };
    const end = () => {
      r.removeEventListener('pointermove', move);
      r.removeEventListener('pointerup', end);
      r.removeEventListener('pointercancel', end);
      state.rulerDrag = null;
    };
    r.addEventListener('pointermove', move);
    r.addEventListener('pointerup', end);
    r.addEventListener('pointercancel', end);
  }

  function onPhoneClick(e) {
    if (state.radial && !e.target.closest('#radial')) closeRadial();
    if (state.menu && !e.target.closest('#ctxMenu')) closeMenu();
    const b = e.target.closest('[data-act]');
    const inPalette = !!e.target.closest('#palette');
    const inFlyout = !!e.target.closest('#flyout');
    const inTabs = !!e.target.closest('#tabs');
    let closedPanel = false;
    if (state.panel === 'search' && !inPalette && !inTabs) { state.panel = null; closedPanel = true; }
    else if (state.panel && state.panel !== 'search' && !inFlyout && !inTabs && !e.target.closest('#popover')) { state.panel = null; closedPanel = true; }
    if (closedPanel) render();
    if (!b) {
      if (state.pop) { state.pop = null; render(); }
      return;
    }
    const act = b.dataset.act, id = b.dataset.id, k = b.dataset.k, v = b.dataset.v;
    if (state.listening && act !== 'bind') state.listening = null;
    if (act !== 'pop' && !b.closest('.popover') && state.pop) state.pop = null;
    switch (act) {
      case 'pop':
        state.panel = null;
        state.pop = state.pop === id ? null : id;
        render();
        return;
      case 'theme':
        setTheme(id);
        return;
      case 'help':
        openHelp();
        return;
      case 'reset':
        resetModel();
        return;
      case 'status': {
        const r = statusEl.getBoundingClientRect();
        const pr = phone.getBoundingClientRect();
        openMenu(r.left - pr.left, r.top - pr.top - 8, state.sel[0] || null);
        return;
      }
      case 'undo': undo(); return;
      case 'redo': redo(); return;
      case 'mode':
        if (state.cmd) cancelCmd();
        state.mode = id;
        state.sel = [];
        state.add = false;
        render();
        return;
      case 'tab':
        if (state.cmd) cancelCmd();
        state.pop = null;
        state.panel = state.panel === id ? null : id;
        state.query = '';
        state.focusSearch = id === 'search';
        render();
        return;
      case 'closePanel':
        state.panel = null;
        render();
        return;
      case 'add':
        state.add = !state.add;
        render();
        return;
      case 'clear':
        state.sel = [];
        render();
        return;
      case 'run':
        runChip(id);
        return;
      case 'tool':
        if (id === 'box' || id === 'cylinder') { addPart(id); return; }
        if (id === 'sketch') { showToast('SKETCH — PREVIEW ONLY'); return; }
        if (id === 'export') { exportOBJ(); return; }
        if (id.startsWith('na:')) { showToast(`${id.slice(3).toUpperCase()} — PREVIEW ONLY`); return; }
        startCmd(id);
        return;
      case 'cmd':
        state.panel = null;
        runPalette(id);
        return;
      case 'field':
        if (state.cmd) { state.edit = null; state.cmd.active = k; render(); }
        return;
      case 'edit':
        if (!state.cmd) return;
        state.cmd.active = k;
        state.edit = { k, base: cmdValue(k) };
        render();
        requestAnimationFrame(() => { const i = $('[data-edit]'); if (i) { i.focus(); i.select(); } });
        return;
      case 'step': {
        if (!state.cmd) return;
        state.edit = null;
        const f = FIELDS[k];
        const cur = cmdValue(k);
        const next = clamp(cur + (+v) * (f.step || 1), f.min, f.max);
        setCmdValue(k, next);
        applyPreview();
        render();
        return;
      }
      case 'opt':
        if (!state.cmd) return;
        state.cmd[k] = v;
        applyPreview();
        render();
        return;
      case 'toggle':
        if (!state.cmd) return;
        state.cmd[k] = !state.cmd[k];
        applyPreview();
        render();
        return;
      case 'more':
        if (!state.cmd) return;
        state.cmd.more = !state.cmd.more;
        render();
        return;
      case 'done': commitCmd(); return;
      case 'cancel': cancelCmd(); return;
      case 'pick': {
        const p = partById(id);
        if (!p) return;
        state.mode = 'solid';
        state.sel = [{ type: 'solid', part: id }];
        state.panel = null;
        render();
        return;
      }
      case 'rename':
        startRename(id);
        return;
      case 'hide': {
        const p = partById(id);
        if (!p) return;
        pushHistory();
        p.hidden = !p.hidden;
        state.rev++;
        if (p.hidden) state.sel = state.sel.filter(s => s.part !== p.id);
        render();
        return;
      }
      case 'lock': {
        const p = partById(id);
        if (!p) return;
        p.locked = !p.locked;
        if (p.locked) state.sel = state.sel.filter(s => s.part !== p.id);
        render();
        return;
      }
      case 'snaptoggle':
        state[k] = !state[k];
        render();
        return;
      case 'snapkey':
        state.snaps[k] = !state.snaps[k];
        render();
        return;
      case 'snapopt':
        if (k === 'gridStep') state.gridStep = +v;
        else if (k === 'units') state.units = v;
        else if (k === 'plane') state.plane = v;
        showToast(`${k === 'gridStep' ? 'GRID' : k === 'units' ? 'UNITS' : 'PLANE'} — ${String(v).toUpperCase()}`);
        render();
        return;
      case 'clearSearch':
        state.query = '';
        render();
        requestAnimationFrame(() => { const i = $('[data-search]'); if (i) i.focus(); });
        return;
      case 'view':
        setView(id);
        return;
      case 'cube':
        setOrientation(parseFloat(b.dataset.yaw || '0'), parseFloat(b.dataset.pitch || '0'), b.dataset.name);
        return;
      case 'roll':
        rollCamera(+v);
        return;
      case 'fit':
        fitAll();
        return;
      case 'toggleView':
        toggleView(k);
        return;
      case 'file':
        fileAction(id);
        return;
      case 'radialClose':
        closeRadial();
        return;
      case 'boxMode':
        state.boxMode = !state.boxMode;
        showToast(`BOX SELECT ${state.boxMode ? 'ON' : 'OFF'}`);
        render();
        return;
      case 'bind':
        state.listening = id;
        render();
        return;
      case 'resetKeys':
        state.keys = { ...DEFAULT_KEYS };
        state.listening = null;
        saveKeys();
        showToast('KEYS RESET');
        render();
        return;
      case 'restore':
        restoreHistory(+id);
        return;
      case 'groupPick':
        pickGroup(id);
        return;
      case 'groupHide':
        groupToggle(id, 'hidden');
        return;
      case 'groupLock':
        groupToggle(id, 'locked');
        return;
      case 'groupCollapse':
        groupCollapse(id);
        return;
      case 'ungroup':
        ungroup(id);
        return;
      case 'menu': {
        const which = id;
        closeMenu();
        closeRadial();
        if (which === 'loop') selectEdgeLoop(state.sel.find(s => s.type === 'edge'));
        else if (which === 'ring') selectEdgeRing(state.sel.find(s => s.type === 'edge'));
        else if (which === 'group') groupSelection();
        else if (which === 'instance') instanceSelected();
        else if (which === 'unique') makeUnique();
        else if (which === 'parallel') selectParallelFaces();
        else if (which === 'faces') selectAllFacesOfSelection();
        else if (which === 'isolate') isolateSelection();
        else if (which === 'hide') hideSelection();
        else if (which === 'showAll') showAll();
        else if (which === 'duplicate') duplicateSelected();
        else if (which === 'delete') deleteSelected();
        else if (which === 'measure') startCmd('measure');
        else if (which === 'selectAll') selectAll();
        else if (which === 'fitAll') fitAll();
        else if (which === 'keys') openHelp();
        return;
      }
    }
  }

  function endEdit(commit) {
    const ed = state.edit;
    if (!ed) return;
    state.edit = null;
    if (!commit) { setCmdValue(ed.k, ed.base); applyPreview(); }
    render();
  }

  function onInput(e) {
    if (e.target.matches('[data-edit]')) {
      const k = e.target.dataset.edit, f = FIELDS[k];
      const raw = parseFloat(e.target.value.replace(',', '.'));
      if (f && Number.isFinite(raw)) {
        setCmdValue(k, clamp(raw, f.min, f.max));
        applyPreview();
        draw();
        updateRuler();
      }
      return;
    }
    if (e.target.matches('[data-search]')) {
      state.query = e.target.value;
      const box = $('.search-results');
      if (box) box.innerHTML = searchResultsHTML();
    }
  }

  function onKeyDown(e) {
    const t = e.target;
    if (state.listening) {
      e.preventDefault();
      if (e.key === 'Escape') { state.listening = null; render(); return; }
      if (['ShiftLeft', 'ShiftRight', 'ControlLeft', 'ControlRight', 'AltLeft', 'AltRight', 'MetaLeft', 'MetaRight', 'Tab', 'Enter'].includes(e.code)) return;
      const dup = Object.entries(state.keys).find(([a, k]) => a !== state.listening && k === e.code);
      if (dup) { showToast('KEY IN USE'); return; }
      state.keys[state.listening] = e.code;
      state.listening = null;
      saveKeys();
      showToast(`KEY SET — ${keyLabel(e.code)}`);
      render();
      return;
    }
    const typing = t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA');
    if (t && t.matches('[data-rename]')) {
      if (e.key === 'Enter') { e.preventDefault(); endRename(true); }
      else if (e.key === 'Escape') { e.preventDefault(); endRename(false); }
      return;
    }
    if (state.edit) {
      if (e.key === 'Enter') { e.preventDefault(); endEdit(true); }
      else if (e.key === 'Escape') { e.preventDefault(); endEdit(false); }
      return;
    }
    if (e.key === 'Escape') {
      if (typing) {
        t.blur();
        if (t.matches('[data-search]') && state.panel === 'search') { state.panel = null; render(); }
        return;
      }
      if (state.radial) { closeRadial(); return; }
      if (state.menu) { closeMenu(); return; }
      if (state.pop) { state.pop = null; render(); }
      else if (state.cmd) cancelCmd();
      else if (state.panel) { state.panel = null; render(); }
      else if (state.sel.length) { state.sel = []; render(); }
      return;
    }
    if (typing) {
      if (e.key === 'Enter' && t.matches('[data-search]')) {
        const first = $('.search-results .cmd-row');
        if (first) first.click();
      }
      return;
    }
    const mod = e.metaKey || e.ctrlKey;
    if (mod && (e.key === 'z' || e.key === 'Z')) { e.preventDefault(); e.shiftKey ? redo() : undo(); return; }
    if (mod && (e.key === 'y' || e.key === 'Y')) { e.preventDefault(); redo(); return; }
    if (mod && (e.key === 's' || e.key === 'S')) { e.preventDefault(); saveDraft(); return; }
    if (mod && (e.key === 'o' || e.key === 'O')) { e.preventDefault(); openDraft(); return; }
    if (mod && (e.key === 'k' || e.key === 'K')) { e.preventDefault(); state.panel = 'search'; state.query = ''; state.focusSearch = true; render(); return; }
    if (mod) return;
    if (e.key === '/') { e.preventDefault(); state.panel = 'search'; state.query = ''; state.focusSearch = true; render(); return; }
    if (e.code === 'Numpad1') { setView('FRONT'); return; }
    if (e.code === 'Numpad3') { setView('RIGHT'); return; }
    if (e.code === 'Numpad7') { setView('TOP'); return; }
    if (e.code === 'Numpad5') { toggleView('ortho'); return; }
    if (e.key >= '1' && e.key <= '5') { setMode(['point', 'edge', 'face', 'solid', 'all'][+e.key - 1]); return; }
    if (e.code === 'Space' && t && t.tagName === 'BUTTON') return;
    if (e.key === '[') { rollCamera(-90); return; }
    if (e.key === ']') { rollCamera(90); return; }
    if (e.code === 'KeyW') { toggleView('wire'); return; }
    if (e.code === 'KeyD' && e.shiftKey) { duplicateSelected(); return; }
    const act = Object.keys(state.keys).find(a => state.keys[a] === e.code);
    if (act) {
      if (act === 'focus') { e.preventDefault(); focusSelection(); return; }
      if (act === 'selectAll') { e.altKey ? invertSelection() : selectAll(); return; }
      if (act === 'delete') { deleteSelected(); return; }
      if (act === 'fit') { fitAll(); return; }
      runPalette(act);
      return;
    }
    if (e.key === '?') { openHelp(); return; }
    if (e.key === 'Enter') {
      if (state.cmd && state.cmd.id === 'measure') showToast('MEASURE — TAP TWO POINTS');
      else if (state.cmd) commitCmd();
      return;
    }
  }

  function setTheme(theme) {
    state.theme = theme;
    phone.dataset.theme = theme;
    dotPattern = null;
    showToast(`${theme === 'paper' ? 'PAPER' : 'INK'} THEME`);
    render();
  }

  /* ---------- init ---------- */
  $$('[data-icon]').forEach(el => { el.innerHTML = icon(el.dataset.icon, 18); });
  canvas.addEventListener('pointerdown', onPointerDown);
  canvas.addEventListener('pointermove', onPointerMove);
  canvas.addEventListener('pointerup', onPointerUp);
  canvas.addEventListener('pointercancel', onPointerUp);
  canvas.addEventListener('wheel', onWheel, { passive: false });
  canvas.addEventListener('contextmenu', (e) => {
    e.preventDefault();
    const [x, y] = localPoint(e);
    const hit = pick(x, y);
    if (hit && !state.sel.some(s => s.part === hit.part && (hit.type === 'solid' || s.key === hit.key))) state.sel = [hit];
    if (!hit) state.sel = [];
    openMenu(x, y, hit);
  });
  canvas.addEventListener('pointerleave', () => { if (state.hover) { state.hover = null; draw(); } canvas.style.cursor = 'grab'; });
  phone.addEventListener('focusout', (e) => {
    if (e.target.matches('[data-edit]') && state.edit) endEdit(true);
    if (e.target.matches('[data-rename]') && state.rename) endRename(true);
  });
  phone.addEventListener('click', onPhoneClick);
  phone.addEventListener('pointerdown', onRulerDown);
  phone.addEventListener('input', onInput);
  window.addEventListener('keydown', onKeyDown);
  window.addEventListener('resize', sizeCanvas);
  window.addEventListener('load', sizeCanvas);
  sizeCanvas();
  requestAnimationFrame(sizeCanvas);
  render();
})();
