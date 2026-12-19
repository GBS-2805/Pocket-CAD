import test from 'node:test';
import assert from 'node:assert/strict';
import {
  ensureManifoldKernel,
  executeKernelRequest,
} from './app/src/main/assets/kernel/kernel_rpc.js';

const CUBE_INDICES = [
  0, 2, 1, 0, 3, 2,
  4, 5, 6, 4, 6, 7,
  0, 1, 5, 0, 5, 4,
  2, 3, 7, 2, 7, 6,
  0, 4, 7, 0, 7, 3,
  1, 2, 6, 1, 6, 5,
];

function makeBox(x0, y0, z0, x1, y1, z1) {
  return {
    vertices: [
      x0, y0, z0,
      x1, y0, z0,
      x1, y1, z0,
      x0, y1, z0,
      x0, y0, z1,
      x1, y0, z1,
      x1, y1, z1,
      x0, y1, z1,
    ],
    indices: CUBE_INDICES,
  };
}

function inspectMesh(vertices, indices) {
  assert.ok(Array.isArray(vertices) && vertices.length > 0, 'vertices must be non-empty');
  assert.equal(vertices.length % 3, 0, 'vertices must be xyz triples');
  assert.ok(
    Array.isArray(indices) && indices.length > 0 && indices.length % 3 === 0,
    'indices must contain whole triangles',
  );

  const vertexCount = vertices.length / 3;
  for (const value of vertices) {
    assert.ok(Number.isFinite(value), 'vertex coordinate must be finite');
  }
  for (const index of indices) {
    assert.ok(
      Number.isInteger(index) && index >= 0 && index < vertexCount,
      'triangle index must reference a valid vertex',
    );
  }

  const halfEdges = new Map();
  let volume = 0;
  let area = 0;
  const at = (index) => [
    vertices[index * 3],
    vertices[index * 3 + 1],
    vertices[index * 3 + 2],
  ];

  for (let t = 0; t < indices.length; t += 3) {
    const i0 = indices[t];
    const i1 = indices[t + 1];
    const i2 = indices[t + 2];
    const a = at(i0);
    const b = at(i1);
    const c = at(i2);

    for (const [u, v] of [[i0, i1], [i1, i2], [i2, i0]]) {
      const key = `${u}>${v}`;
      halfEdges.set(key, (halfEdges.get(key) ?? 0) + 1);
    }

    volume += (
      a[0] * (b[1] * c[2] - b[2] * c[1]) +
      a[1] * (b[2] * c[0] - b[0] * c[2]) +
      a[2] * (b[0] * c[1] - b[1] * c[0])
    ) / 6;

    const e1 = [b[0] - a[0], b[1] - a[1], b[2] - a[2]];
    const e2 = [c[0] - a[0], c[1] - a[1], c[2] - a[2]];
    const nx = e1[1] * e2[2] - e1[2] * e2[1];
    const ny = e1[2] * e2[0] - e1[0] * e2[2];
    const nz = e1[0] * e2[1] - e1[1] * e2[0];
    area += 0.5 * Math.hypot(nx, ny, nz);
  }

  let watertight = halfEdges.size > 0;
  for (const [key, count] of halfEdges) {
    const [u, v] = key.split('>');
    if (count !== 1 || halfEdges.get(`${v}>${u}`) !== 1) {
      watertight = false;
      break;
    }
  }

  return {
    volume,
    area,
    triangleCount: indices.length / 3,
    vertexCount,
    watertight,
  };
}

function assertClose(actual, expected, epsilon, message) {
  assert.ok(
    Math.abs(actual - expected) <= epsilon,
    `${message}: expected ${expected}, got ${actual}`,
  );
}

test('bundled Manifold JS/WASM kernel loads and caches the real module', async () => {
  const first = await ensureManifoldKernel();
  const second = await ensureManifoldKernel();
  assert.equal(first, second);
  assert.equal(typeof first.setup, 'function');
  assert.equal(typeof first.Manifold, 'function');
  assert.equal(typeof first.Manifold.ofMesh, 'function');
  assert.equal(typeof first.Mesh, 'function');
});

test('boolean operations produce exact watertight solids from the WASM kernel', async () => {
  const boxA = makeBox(0, 0, 0, 2, 2, 2);
  const boxB = makeBox(1, 1, 1, 3, 3, 3);
  const operations = [
    { name: 'UNION', volume: 15, area: 42 },
    { name: 'INTERSECT', volume: 1, area: 6 },
    { name: 'DIFFERENCE', volume: 7, area: 24 },
  ];

  for (const operation of operations) {
    const id = `bool_${operation.name.toLowerCase()}`;
    const response = await executeKernelRequest({
      id,
      op: 'boolean',
      args: {
        operation: operation.name,
        vertA: boxA.vertices,
        idxA: boxA.indices,
        vertB: boxB.vertices,
        idxB: boxB.indices,
      },
    });

    assert.equal(response.id, id);
    assert.equal(response.ok, true, response.error);
    const mesh = inspectMesh(response.vertices, response.indices);
    assert.equal(mesh.watertight, true, `${operation.name} mesh must be closed`);
    assertClose(mesh.volume, operation.volume, 1e-6, `${operation.name} mesh volume`);
    assertClose(mesh.area, operation.area, 1e-6, `${operation.name} mesh area`);
    assertClose(response.volumeUnits3, operation.volume, 1e-6, `${operation.name} reported volume`);
    assertClose(response.areaUnits2, operation.area, 1e-6, `${operation.name} reported area`);
  }
});

test('convexHull builds an exact closed prism from two adjacent boxes', async () => {
  const boxA = makeBox(0, 0, 0, 1, 1, 1);
  const boxB = makeBox(1, 0, 0, 2, 1, 1);
  const response = await executeKernelRequest({
    id: 'hull_boxes',
    op: 'convexHull',
    args: {
      vertA: boxA.vertices,
      idxA: boxA.indices,
      vertB: boxB.vertices,
      idxB: boxB.indices,
    },
  });

  assert.equal(response.id, 'hull_boxes');
  assert.equal(response.ok, true, response.error);
  const mesh = inspectMesh(response.vertices, response.indices);
  assert.equal(mesh.watertight, true, 'hull mesh must be closed');
  assertClose(mesh.volume, 2, 1e-6, 'hull mesh volume');
  assertClose(mesh.area, 10, 1e-6, 'hull mesh area');

  const single = await executeKernelRequest({
    id: 'hull_single',
    op: 'convexHull',
    args: { vertA: boxA.vertices, idxA: boxA.indices },
  });
  assert.equal(single.ok, true, single.error);
  const singleMesh = inspectMesh(single.vertices, single.indices);
  assert.equal(singleMesh.watertight, true);
  assertClose(singleMesh.volume, 1, 1e-6, 'single-cube hull volume');
  assertClose(singleMesh.area, 6, 1e-6, 'single-cube hull area');
});

test('splitByPlane returns two closed halves and rejects a missed plane', async () => {
  const cube = makeBox(0, 0, 0, 2, 2, 2);
  const response = await executeKernelRequest({
    id: 'split_cube',
    op: 'splitByPlane',
    args: {
      vertA: cube.vertices,
      idxA: cube.indices,
      normal: [1, 0, 0],
      offset: 1,
    },
  });

  assert.equal(response.id, 'split_cube');
  assert.equal(response.ok, true, response.error);
  const positive = inspectMesh(response.vertices, response.indices);
  const negative = inspectMesh(response.secondaryVertices, response.secondaryIndices);
  assert.equal(positive.watertight, true, 'positive half must be closed');
  assert.equal(negative.watertight, true, 'negative half must be closed');
  assertClose(positive.volume, 4, 1e-6, 'positive half volume');
  assertClose(negative.volume, 4, 1e-6, 'negative half volume');
  assertClose(positive.area, 16, 1e-6, 'positive half area');
  assertClose(negative.area, 16, 1e-6, 'negative half area');
  assertClose(response.volumeUnits3, 4, 1e-6, 'positive reported volume');
  assertClose(response.areaUnits2, 16, 1e-6, 'positive reported area');

  const missed = await executeKernelRequest({
    id: 'split_missed',
    op: 'splitByPlane',
    args: {
      vertA: cube.vertices,
      idxA: cube.indices,
      normal: [1, 0, 0],
      offset: 5,
    },
  });
  assert.equal(missed.id, 'split_missed');
  assert.equal(missed.ok, false);
  assert.match(missed.error, /missed solid geometry/i);
});

test('smoothRefine increases mesh density while preserving cube volume and area', async () => {
  const cube = makeBox(0, 0, 0, 2, 2, 2);
  const response = await executeKernelRequest({
    id: 'smooth_cube',
    op: 'smoothRefine',
    args: {
      vertA: cube.vertices,
      idxA: cube.indices,
      subdivisions: 2,
      creaseAngleDeg: 45,
    },
  });

  assert.equal(response.id, 'smooth_cube');
  assert.equal(response.ok, true, response.error);
  const mesh = inspectMesh(response.vertices, response.indices);
  assert.ok(mesh.triangleCount > 12, `expected refined mesh to exceed 12 triangles, got ${mesh.triangleCount}`);
  assert.ok(mesh.vertexCount > 8, `expected more than 8 unique vertices, got ${mesh.vertexCount}`);
  assertClose(mesh.volume, 8, 1e-5, 'refined mesh volume');
  assertClose(mesh.area, 24, 1e-5, 'refined mesh area');
});

test('hollowShell carves a thinner closed shell from a solid cube', async () => {
  const cube = makeBox(0, 0, 0, 2, 2, 2);
  const response = await executeKernelRequest({
    id: 'shell_cube',
    op: 'hollowShell',
    args: {
      vertA: cube.vertices,
      idxA: cube.indices,
      wallUnits: 0.2,
    },
  });

  assert.equal(response.id, 'shell_cube');
  assert.equal(response.ok, true, response.error);
  const mesh = inspectMesh(response.vertices, response.indices);
  assert.equal(mesh.watertight, true, 'hollow shell must be closed');
  assert.ok(mesh.volume > 0 && mesh.volume < 8, `expected shell volume below 8, got ${mesh.volume}`);
  assertClose(mesh.volume, 2.544819041594607, 1e-4, 'shell mesh volume');
  assert.ok(mesh.area > 24, `expected shell surface area above 24, got ${mesh.area}`);
  assertClose(response.volumeUnits3, mesh.volume, 1e-6, 'reported shell volume');
  assertClose(response.areaUnits2, mesh.area, 1e-6, 'reported shell area');
});

test('invalid and impossible kernel requests return structured errors', async () => {
  const cube = makeBox(0, 0, 0, 1, 1, 1);

  const empty = await executeKernelRequest({
    id: 'empty_bool',
    op: 'boolean',
    args: { operation: 'UNION', vertA: [], idxA: [], vertB: [], idxB: [] },
  });
  assert.equal(empty.id, 'empty_bool');
  assert.equal(empty.ok, false);
  assert.match(empty.error, /empty input mesh buffers/i);

  const emptyResult = await executeKernelRequest({
    id: 'empty_result',
    op: 'boolean',
    args: {
      operation: 'DIFFERENCE',
      vertA: cube.vertices,
      idxA: cube.indices,
      vertB: cube.vertices,
      idxB: cube.indices,
    },
  });
  assert.equal(emptyResult.id, 'empty_result');
  assert.equal(emptyResult.ok, false);
  assert.match(emptyResult.error, /empty mesh/i);

  const unknownBoolean = await executeKernelRequest({
    id: 'unknown_bool',
    op: 'boolean',
    args: {
      operation: 'XOR',
      vertA: cube.vertices,
      idxA: cube.indices,
      vertB: cube.vertices,
      idxB: cube.indices,
    },
  });
  assert.equal(unknownBoolean.id, 'unknown_bool');
  assert.equal(unknownBoolean.ok, false);
  assert.match(unknownBoolean.error, /unknown boolean operation/i);

  const unknownOp = await executeKernelRequest({
    id: 'unknown_op',
    op: 'filletEverything',
    args: {},
  });
  assert.equal(unknownOp.id, 'unknown_op');
  assert.equal(unknownOp.ok, false);
  assert.match(unknownOp.error, /unsupported kernel op/i);
});
