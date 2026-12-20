import Module from './manifold.js';

let wasmPromise = null;

export async function ensureManifoldKernel() {
  if (!wasmPromise) {
    wasmPromise = (async () => {
      const wasm = await Module({
        locateFile: (file) => new URL(file, import.meta.url).href,
      });
      wasm.setup();
      return wasm;
    })().catch((error) => {
      // Clear the failed promise so the next call can retry after the kernel
      // files are fixed or become available again.
      wasmPromise = null;
      throw error;
    });
  }
  return wasmPromise;
}

const WELD_QUANT_SCALE = 10000;

function quantKey(x, y, z) {
  return `${Math.round(x * WELD_QUANT_SCALE)},${Math.round(y * WELD_QUANT_SCALE)},${Math.round(z * WELD_QUANT_SCALE)}`;
}

function validateMeshBuffers(vertArr, idxArr, label) {
  if (!Array.isArray(vertArr) || !Array.isArray(idxArr)) {
    throw new Error(`${label}: mesh buffers must be arrays`);
  }
  if (!vertArr.length || !idxArr.length) {
    throw new Error(`${label}: Empty input mesh buffers`);
  }
  if (vertArr.length % 3 !== 0) {
    throw new Error(`${label}: vertices must be xyz triples`);
  }
  if (idxArr.length % 3 !== 0) {
    throw new Error(`${label}: indices must contain whole triangles`);
  }
  const vertexCount = vertArr.length / 3;
  for (let i = 0; i < vertArr.length; i++) {
    if (typeof vertArr[i] !== 'number' || !Number.isFinite(vertArr[i])) {
      throw new Error(`${label}: vertex coordinates must be finite numbers`);
    }
  }
  for (let i = 0; i < idxArr.length; i++) {
    const index = idxArr[i];
    if (typeof index !== 'number' || !Number.isInteger(index) || index < 0 || index >= vertexCount) {
      throw new Error(`${label}: triangle index out of range`);
    }
  }
}

function weldPackedMesh(vertices, indices) {
  const vertexCount = Math.floor(vertices.length / 3);
  const remap = new Array(vertexCount);
  const seen = new Map();
  const outVertices = [];
  const outIndices = [];

  const mapVertex = (index) => {
    if (remap[index] !== undefined) return remap[index];
    const x = vertices[index * 3];
    const y = vertices[index * 3 + 1];
    const z = vertices[index * 3 + 2];
    // Only merge exact duplicate positions. Coarse quantization here could collapse
    // thin intersection slivers and fold triangles in near-coplanar results.
    const key = `${x},${y},${z}`;
    let id = seen.get(key);
    if (id === undefined) {
      id = outVertices.length / 3;
      seen.set(key, id);
      outVertices.push(x, y, z);
    }
    remap[index] = id;
    return id;
  };

  for (let t = 0; t + 2 < indices.length; t += 3) {
    const a = mapVertex(indices[t]);
    const b = mapVertex(indices[t + 1]);
    const c = mapVertex(indices[t + 2]);
    if (a !== b && b !== c && c !== a) {
      outIndices.push(a, b, c);
    }
  }
  return { vertices: outVertices, indices: outIndices };
}

export function extractManifoldMesh(mesh) {
  const numProp = mesh.numProp || 3;
  const vertCount = Math.floor(mesh.vertProperties.length / numProp);
  const vertices = new Array(vertCount * 3);
  for (let i = 0; i < vertCount; i++) {
    const src = i * numProp;
    const dst = i * 3;
    vertices[dst] = Number(mesh.vertProperties[src]);
    vertices[dst + 1] = Number(mesh.vertProperties[src + 1]);
    vertices[dst + 2] = Number(mesh.vertProperties[src + 2]);
  }
  const idxCount = mesh.triVerts.length;
  const indices = new Array(idxCount);
  for (let i = 0; i < idxCount; i++) {
    indices[i] = Number(mesh.triVerts[i]);
  }
  return { vertices, indices };
}

function toManifold(wasm, vertArr, idxArr, label = 'Mesh') {
  validateMeshBuffers(vertArr, idxArr, label);
  const mesh = new wasm.Mesh({
    numProp: 3,
    vertProperties: new Float32Array(vertArr),
    triVerts: new Uint32Array(idxArr),
  });
  mesh.merge();
  return wasm.Manifold.ofMesh(mesh);
}

function packManifoldResult(id, manifold) {
  const volumeUnits3 = Number(manifold.volume());
  const areaUnits2 = Number(manifold.surfaceArea());
  const outMesh = manifold.getMesh(0);
  const rawPacked = extractManifoldMesh(outMesh);
  const packed = weldPackedMesh(rawPacked.vertices, rawPacked.indices);
  if (!packed.indices.length || !packed.vertices.length) {
    return { id, ok: false, error: 'Kernel operation produced empty mesh' };
  }
  return {
    id,
    ok: true,
    vertices: packed.vertices,
    indices: packed.indices,
    volumeUnits3,
    areaUnits2,
  };
}

/**
 * Builds an inner cavity mesh inset by `insetUnits` from every adjacent face plane.
 * Normals are grouped by welded vertex position so seams and triangulation diagonals
 * do not bias the inset. The displacement is scaled by 1 / min(dot(averageNormal, faceNormal))
 * so the wall keeps the requested thickness on each adjacent face.
 */
function buildAveragedInsetVertices(vertArr, idxArr, insetUnits) {
  const vertCount = Math.floor(vertArr.length / 3);
  const posKeys = new Array(vertCount);
  const normalsByPosition = new Map();
  for (let i = 0; i < vertCount; i++) {
    const key = quantKey(vertArr[i * 3], vertArr[i * 3 + 1], vertArr[i * 3 + 2]);
    posKeys[i] = key;
    if (!normalsByPosition.has(key)) normalsByPosition.set(key, new Map());
  }

  for (let t = 0; t + 2 < idxArr.length; t += 3) {
    const i0 = idxArr[t];
    const i1 = idxArr[t + 1];
    const i2 = idxArr[t + 2];
    const ax = vertArr[i0 * 3], ay = vertArr[i0 * 3 + 1], az = vertArr[i0 * 3 + 2];
    const bx = vertArr[i1 * 3], by = vertArr[i1 * 3 + 1], bz = vertArr[i1 * 3 + 2];
    const cx = vertArr[i2 * 3], cy = vertArr[i2 * 3 + 1], cz = vertArr[i2 * 3 + 2];
    const e1x = bx - ax, e1y = by - ay, e1z = bz - az;
    const e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
    const nx = e1y * e2z - e1z * e2y;
    const ny = e1z * e2x - e1x * e2z;
    const nz = e1x * e2y - e1y * e2x;
    const nLen = Math.hypot(nx, ny, nz);
    if (nLen <= 1e-12) continue;
    const ux = nx / nLen, uy = ny / nLen, uz = nz / nLen;
    const normalKey = quantKey(ux, uy, uz);
    const seenPositions = new Set();
    for (const index of [i0, i1, i2]) {
      const pk = posKeys[index];
      if (seenPositions.has(pk)) continue;
      seenPositions.add(pk);
      const map = normalsByPosition.get(pk);
      if (!map.has(normalKey)) {
        map.set(normalKey, [ux, uy, uz]);
      }
    }
  }

  const offsets = new Map();
  for (const [positionKey, normalMap] of normalsByPosition) {
    const normals = Array.from(normalMap.values());
    if (!normals.length) {
      throw new Error('hollowShell input has an unreferenced vertex');
    }
    let sx = 0, sy = 0, sz = 0;
    for (const [nx, ny, nz] of normals) {
      sx += nx;
      sy += ny;
      sz += nz;
    }
    const len = Math.hypot(sx, sy, sz);
    if (len < 1e-6) {
      throw new Error('hollowShell input has opposing face normals');
    }
    const dx = sx / len, dy = sy / len, dz = sz / len;
    let minDot = Infinity;
    for (const [nx, ny, nz] of normals) {
      const dot = dx * nx + dy * ny + dz * nz;
      if (dot < minDot) minDot = dot;
    }
    if (!(minDot > 0.05)) {
      throw new Error('hollowShell input has a sharp or inverted vertex');
    }
    const distance = insetUnits / minDot;
    offsets.set(positionKey, [-dx * distance, -dy * distance, -dz * distance]);
  }

  const innerVerts = new Array(vertArr.length);
  for (let i = 0; i < vertCount; i++) {
    const off = offsets.get(posKeys[i]);
    innerVerts[i * 3] = vertArr[i * 3] + off[0];
    innerVerts[i * 3 + 1] = vertArr[i * 3 + 1] + off[1];
    innerVerts[i * 3 + 2] = vertArr[i * 3 + 2] + off[2];
  }
  return innerVerts;
}

export async function executeKernelRequest(request) {
  const id = request && request.id !== undefined ? String(request.id) : '';
  const op = request && request.op !== undefined ? String(request.op) : '';
  const args = request && request.args && typeof request.args === 'object' ? request.args : {};

  const toDelete = [];
  const track = (m) => {
    if (m) toDelete.push(m);
    return m;
  };

  try {
    const wasm = await ensureManifoldKernel();

    if (op === 'boolean') {
      const vertA = args.vertA;
      const idxA = args.idxA;
      const vertB = args.vertB;
      const idxB = args.idxB;
      const boolOp = String(args.operation || 'DIFFERENCE').toUpperCase();
      if (boolOp !== 'UNION' && boolOp !== 'INTERSECT' && boolOp !== 'DIFFERENCE') {
        throw new Error('Unknown boolean operation: ' + boolOp);
      }
      const mA = track(toManifold(wasm, vertA, idxA, 'Mesh A'));
      const mB = track(toManifold(wasm, vertB, idxB, 'Mesh B'));
      let out = null;
      if (boolOp === 'UNION') {
        out = track(mA.add(mB));
      } else if (boolOp === 'INTERSECT') {
        out = track(mA.intersect(mB));
      } else {
        out = track(mA.subtract(mB));
      }
      return packManifoldResult(id, out);
    }

    if (op === 'convexHull') {
      const vertA = args.vertA;
      const idxA = args.idxA;
      const mA = track(toManifold(wasm, vertA, idxA, 'Mesh A'));
      const hulls = [mA];
      const hasB = (args.vertB !== undefined || args.idxB !== undefined) && !(
        Array.isArray(args.vertB) && args.vertB.length === 0 &&
        Array.isArray(args.idxB) && args.idxB.length === 0
      );
      if (hasB) {
        hulls.push(track(toManifold(wasm, args.vertB, args.idxB, 'Mesh B')));
      }
      const out = track(wasm.Manifold.hull(hulls));
      return packManifoldResult(id, out);
    }

    if (op === 'smoothRefine') {
      const vertA = args.vertA;
      const idxA = args.idxA;
      const rawSub = args.subdivisions === undefined ? 3 : args.subdivisions;
      if (typeof rawSub !== 'number' || !Number.isFinite(rawSub)) {
        throw new Error('smoothRefine subdivisions must be a finite number');
      }
      const nSub = Math.max(2, Math.min(5, Math.round(rawSub)));
      const rawCrease = args.creaseAngleDeg === undefined ? 45 : args.creaseAngleDeg;
      if (typeof rawCrease !== 'number' || !Number.isFinite(rawCrease)) {
        throw new Error('smoothRefine creaseAngleDeg must be a finite number');
      }
      const creaseDeg = Math.max(15, Math.min(89, rawCrease));
      const mA = track(toManifold(wasm, vertA, idxA, 'Mesh A'));
      const smoothed = track(mA.calculateNormals(0, creaseDeg));
      const refined = track(smoothed.refine(nSub));
      return packManifoldResult(id, refined);
    }

    if (op === 'splitByPlane') {
      const vertA = args.vertA;
      const idxA = args.idxA;
      const rawNormal = args.normal === undefined ? [0, 1, 0] : args.normal;
      if (!Array.isArray(rawNormal) || rawNormal.length !== 3) {
        throw new Error('splitByPlane normal must contain three finite numbers');
      }
      const normal = rawNormal.map((value) => {
        if (typeof value !== 'number' || !Number.isFinite(value)) {
          throw new Error('splitByPlane normal must contain three finite numbers');
        }
        return value;
      });
      if (Math.hypot(normal[0], normal[1], normal[2]) <= 1e-8) {
        throw new Error('splitByPlane normal must be non-zero');
      }
      const rawOffset = args.offset === undefined ? 0 : args.offset;
      if (typeof rawOffset !== 'number' || !Number.isFinite(rawOffset)) {
        throw new Error('splitByPlane offset must be a finite number');
      }
      const offset = rawOffset;
      const mA = track(toManifold(wasm, vertA, idxA, 'Mesh A'));
      const halves = mA.splitByPlane(normal, offset);
      const posHalf = track(halves[0]);
      const negHalf = track(halves[1]);
      const posPacked = packManifoldResult(id, posHalf);
      const negPacked = packManifoldResult(id, negHalf);
      if (!posPacked.ok || !negPacked.ok) {
        return { id, ok: false, error: 'Split plane missed solid geometry' };
      }
      return {
        id,
        ok: true,
        vertices: posPacked.vertices,
        indices: posPacked.indices,
        volumeUnits3: posPacked.volumeUnits3,
        areaUnits2: posPacked.areaUnits2,
        secondaryVertices: negPacked.vertices,
        secondaryIndices: negPacked.indices,
      };
    }

    if (op === 'hollowShell') {
      const vertA = args.vertA;
      const idxA = args.idxA;
      const rawWall = args.wallUnits === undefined ? 0.2 : args.wallUnits;
      if (typeof rawWall !== 'number' || !Number.isFinite(rawWall) || rawWall <= 0) {
        throw new Error('hollowShell wallUnits must be a positive finite number');
      }
      const wallUnits = Math.max(0.03, rawWall);
      const mA = track(toManifold(wasm, vertA, idxA, 'Mesh A'));
      const outerVolume = Number(mA.volume());
      let out = null;

      try {
        const innerVerts = buildAveragedInsetVertices(vertA, idxA, wallUnits);
        const mInner = track(toManifold(wasm, innerVerts, idxA, 'Inner shell mesh'));
        const candidate = track(mA.subtract(mInner));
        const candidateVolume = Number(candidate.volume());
        if (
          !candidate.isEmpty() &&
          candidateVolume > 1e-5 &&
          candidateVolume < outerVolume - 1e-5
        ) {
          out = candidate;
        }
      } catch (_) {
        out = null;
      }

      if (!out) {
        const bbox = mA.boundingBox();
        const cx = (bbox.min[0] + bbox.max[0]) * 0.5;
        const cy = (bbox.min[1] + bbox.max[1]) * 0.5;
        const cz = (bbox.min[2] + bbox.max[2]) * 0.5;
        const sx = Math.max(0.25, ((bbox.max[0] - bbox.min[0]) - wallUnits * 2) / Math.max(0.05, bbox.max[0] - bbox.min[0]));
        const sy = Math.max(0.25, ((bbox.max[1] - bbox.min[1]) - wallUnits * 2) / Math.max(0.05, bbox.max[1] - bbox.min[1]));
        const sz = Math.max(0.25, ((bbox.max[2] - bbox.min[2]) - wallUnits * 2) / Math.max(0.05, bbox.max[2] - bbox.min[2]));
        const centered = track(mA.translate([-cx, -cy, -cz]));
        const scaled = track(centered.scale([sx, sy, sz]));
        const cavity = track(scaled.translate([cx, cy, cz]));
        out = track(mA.subtract(cavity));
      }

      return packManifoldResult(id, out);
    }

    throw new Error('Unsupported kernel op: ' + op);
  } catch (err) {
    return {
      id,
      ok: false,
      error: String(err && err.message ? err.message : err),
    };
  } finally {
    for (let i = toDelete.length - 1; i >= 0; i--) {
      try { toDelete[i].delete(); } catch (_) {}
    }
  }
}
