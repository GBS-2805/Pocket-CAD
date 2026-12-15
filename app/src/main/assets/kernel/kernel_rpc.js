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
    })();
  }
  return wasmPromise;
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

function toManifold(wasm, vertArr, idxArr) {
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
  const packed = extractManifoldMesh(outMesh);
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

function buildAveragedInsetVertices(vertArr, idxArr, insetUnits) {
  const vertCount = Math.floor(vertArr.length / 3);
  const sumNx = new Float64Array(vertCount);
  const sumNy = new Float64Array(vertCount);
  const sumNz = new Float64Array(vertCount);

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
    if (nLen > 1e-8) {
      const ux = nx / nLen, uy = ny / nLen, uz = nz / nLen;
      sumNx[i0] += ux; sumNy[i0] += uy; sumNz[i0] += uz;
      sumNx[i1] += ux; sumNy[i1] += uy; sumNz[i1] += uz;
      sumNx[i2] += ux; sumNy[i2] += uy; sumNz[i2] += uz;
    }
  }

  const innerVerts = new Float32Array(vertArr.length);
  for (let i = 0; i < vertCount; i++) {
    const nx = sumNx[i], ny = sumNy[i], nz = sumNz[i];
    const len = Math.hypot(nx, ny, nz);
    const scale = len > 1e-6 ? insetUnits / len : 0;
    innerVerts[i * 3] = vertArr[i * 3] - nx * scale;
    innerVerts[i * 3 + 1] = vertArr[i * 3 + 1] - ny * scale;
    innerVerts[i * 3 + 2] = vertArr[i * 3 + 2] - nz * scale;
  }
  return innerVerts;
}

export async function executeKernelRequest(request) {
  const id = request && request.id !== undefined ? String(request.id) : '';
  const op = request && request.op !== undefined ? String(request.op) : '';
  const args = (request && request.args) || {};

  const toDelete = [];
  const track = (m) => {
    if (m) toDelete.push(m);
    return m;
  };

  try {
    const wasm = await ensureManifoldKernel();

    if (op === 'boolean') {
      const vertA = args.vertA || [];
      const idxA = args.idxA || [];
      const vertB = args.vertB || [];
      const idxB = args.idxB || [];
      if (!vertA.length || !idxA.length || !vertB.length || !idxB.length) {
        return { id, ok: false, error: 'Empty input mesh buffers' };
      }
      const mA = track(toManifold(wasm, vertA, idxA));
      const mB = track(toManifold(wasm, vertB, idxB));
      const boolOp = String(args.operation || 'DIFFERENCE').toUpperCase();
      let out = null;
      if (boolOp === 'UNION') {
        out = track(mA.add(mB));
      } else if (boolOp === 'INTERSECT') {
        out = track(mA.intersect(mB));
      } else if (boolOp === 'DIFFERENCE') {
        out = track(mA.subtract(mB));
      } else {
        throw new Error('Unknown boolean operation: ' + boolOp);
      }
      return packManifoldResult(id, out);
    }

    if (op === 'convexHull') {
      const vertA = args.vertA || [];
      const idxA = args.idxA || [];
      if (!vertA.length || !idxA.length) {
        return { id, ok: false, error: 'Empty input mesh buffers' };
      }
      const mA = track(toManifold(wasm, vertA, idxA));
      const hulls = [mA];
      if (args.vertB && args.idxB && args.vertB.length && args.idxB.length) {
        hulls.push(track(toManifold(wasm, args.vertB, args.idxB)));
      }
      const out = track(wasm.Manifold.hull(hulls));
      return packManifoldResult(id, out);
    }

    if (op === 'smoothRefine') {
      const vertA = args.vertA || [];
      const idxA = args.idxA || [];
      if (!vertA.length || !idxA.length) {
        return { id, ok: false, error: 'Empty input mesh buffers' };
      }
      const nSub = Math.max(2, Math.min(5, Number(args.subdivisions || 3)));
      const creaseDeg = Math.max(15, Math.min(89, Number(args.creaseAngleDeg || 45)));
      const mA = track(toManifold(wasm, vertA, idxA));
      const smoothed = track(mA.calculateNormals(0, creaseDeg));
      const refined = track(smoothed.refine(nSub));
      return packManifoldResult(id, refined);
    }

    if (op === 'splitByPlane') {
      const vertA = args.vertA || [];
      const idxA = args.idxA || [];
      if (!vertA.length || !idxA.length) {
        return { id, ok: false, error: 'Empty input mesh buffers' };
      }
      const mA = track(toManifold(wasm, vertA, idxA));
      const normal = Array.isArray(args.normal) && args.normal.length === 3
        ? [Number(args.normal[0]), Number(args.normal[1]), Number(args.normal[2])]
        : [0, 1, 0];
      const offset = Number(args.offset || 0);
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
      const vertA = args.vertA || [];
      const idxA = args.idxA || [];
      if (!vertA.length || !idxA.length) {
        return { id, ok: false, error: 'Empty input mesh buffers' };
      }
      const wallUnits = Math.max(0.03, Number(args.wallUnits || 0.2));
      const mA = track(toManifold(wasm, vertA, idxA));
      let out = null;

      try {
        const innerVerts = buildAveragedInsetVertices(vertA, idxA, wallUnits);
        const mInner = track(toManifold(wasm, innerVerts, idxA));
        const candidate = track(mA.subtract(mInner));
        if (!candidate.isEmpty() && Number(candidate.volume()) > 1e-5) {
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
