import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { fileURLToPath, pathToFileURL } from 'node:url';
import {
  ensureManifoldKernel,
  executeKernelRequest,
} from './app/src/main/assets/kernel/kernel_rpc.js';

const rootDir = path.dirname(fileURLToPath(import.meta.url));
const kernelDir = path.join(rootDir, 'app/src/main/assets/kernel');
const fixture = JSON.parse(
  fs.readFileSync(path.join(rootDir, 'test-fixtures/manifold_kernel_fixtures.json'), 'utf8'),
);
const manifest = JSON.parse(
  fs.readFileSync(path.join(kernelDir, 'kernel-manifest.json'), 'utf8'),
);
const TEST_TIMEOUT = { timeout: 30_000 };

function assertClose(actual, expected, epsilon, message) {
  assert.ok(
    Math.abs(actual - expected) <= epsilon,
    `${message}: expected ${expected} +/- ${epsilon}, got ${actual}`,
  );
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
  let minX = Infinity;
  let minY = Infinity;
  let minZ = Infinity;
  let maxX = -Infinity;
  let maxY = -Infinity;
  let maxZ = -Infinity;
  const at = (index) => [
    vertices[index * 3],
    vertices[index * 3 + 1],
    vertices[index * 3 + 2],
  ];

  for (let i = 0; i < vertexCount; i++) {
    const x = vertices[i * 3];
    const y = vertices[i * 3 + 1];
    const z = vertices[i * 3 + 2];
    if (x < minX) minX = x;
    if (y < minY) minY = y;
    if (z < minZ) minZ = z;
    if (x > maxX) maxX = x;
    if (y > maxY) maxY = y;
    if (z > maxZ) maxZ = z;
  }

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

  let openHalfEdges = 0;
  for (const [key, count] of halfEdges) {
    const [u, v] = key.split('>');
    if (count !== 1 || halfEdges.get(`${v}>${u}`) !== 1) {
      openHalfEdges++;
    }
  }

  return {
    volume,
    area,
    triangleCount: indices.length / 3,
    vertexCount,
    watertight: halfEdges.size > 0 && openHalfEdges === 0,
    openHalfEdges,
    boundsMin: [minX, minY, minZ],
    boundsMax: [maxX, maxY, maxZ],
  };
}

function weldTestMesh(vertices, indices, quantScale = 10000) {
  const remap = new Map();
  const outVertices = [];
  const outIndices = [];
  const mapIndex = (index) => {
    const x = vertices[index * 3];
    const y = vertices[index * 3 + 1];
    const z = vertices[index * 3 + 2];
    const key = [
      Math.round(x * quantScale),
      Math.round(y * quantScale),
      Math.round(z * quantScale),
    ].join(',');
    let id = remap.get(key);
    if (id === undefined) {
      id = outVertices.length / 3;
      remap.set(key, id);
      outVertices.push(x, y, z);
    }
    return id;
  };
  for (let t = 0; t + 2 < indices.length; t += 3) {
    const a = mapIndex(indices[t]);
    const b = mapIndex(indices[t + 1]);
    const c = mapIndex(indices[t + 2]);
    if (a !== b && b !== c && c !== a) outIndices.push(a, b, c);
  }
  return { vertices: outVertices, indices: outIndices };
}

function meshFromFixture(name) {
  const mesh = fixture.meshes[name];
  assert.ok(mesh, `Missing fixture mesh: ${name}`);
  return mesh;
}

function assertMeshResponse(response, expected, options = {}) {
  const { id, epsilon = 1e-5, label = id ?? 'mesh' } = options;
  if (id !== undefined) assert.equal(response.id, String(id));
  assert.equal(response.ok, true, `${label}: ${response.error}`);
  const mesh = inspectMesh(response.vertices, response.indices);
  assert.equal(mesh.watertight, true, `${label}: mesh must be closed (open half-edges=${mesh.openHalfEdges})`);
  if (expected.volumeUnits3 !== undefined) {
    assertClose(mesh.volume, expected.volumeUnits3, epsilon, `${label} mesh volume`);
    assertClose(response.volumeUnits3, expected.volumeUnits3, epsilon, `${label} reported volume`);
  }
  if (expected.areaUnits2 !== undefined) {
    assertClose(mesh.area, expected.areaUnits2, epsilon, `${label} mesh area`);
    assertClose(response.areaUnits2, expected.areaUnits2, epsilon, `${label} reported area`);
  }
  return mesh;
}

function startKernelBridge() {
  const child = spawn(
    process.execPath,
    [path.join(rootDir, 'tools/manifold_kernel_bridge.mjs')],
    { cwd: rootDir, stdio: ['pipe', 'pipe', 'pipe'] },
  );
  let stdoutBuffer = '';
  let stderr = '';
  const bufferedLines = [];
  const pending = [];
  const exitPromise = new Promise((resolve) => {
    child.once('exit', (code, signal) => {
      while (pending.length) {
        const entry = pending.shift();
        clearTimeout(entry.timer);
        entry.reject(new Error(`Bridge exited (code=${code}, signal=${signal}): ${stderr}`));
      }
      resolve({ code, signal });
    });
  });

  child.stderr.on('data', (chunk) => {
    stderr += chunk.toString();
  });
  child.stdout.on('data', (chunk) => {
    stdoutBuffer += chunk.toString();
    for (;;) {
      const newline = stdoutBuffer.indexOf('\n');
      if (newline < 0) break;
      const line = stdoutBuffer.slice(0, newline).trim();
      stdoutBuffer = stdoutBuffer.slice(newline + 1);
      if (!line) continue;
      const waiter = pending.shift();
      if (waiter) {
        clearTimeout(waiter.timer);
        waiter.resolve(line);
      } else {
        bufferedLines.push(line);
      }
    }
  });

  function nextLine(timeoutMs = 15_000) {
    if (bufferedLines.length) return Promise.resolve(bufferedLines.shift());
    return new Promise((resolve, reject) => {
      const entry = {
        resolve,
        reject,
        timer: setTimeout(() => {
          const index = pending.indexOf(entry);
          if (index >= 0) pending.splice(index, 1);
          reject(new Error(`Timed out waiting for bridge response. stderr=${stderr}`));
        }, timeoutMs),
      };
      pending.push(entry);
    });
  }

  async function sendRaw(rawLine) {
    child.stdin.write(rawLine + '\n');
    const line = await nextLine();
    return JSON.parse(line);
  }

  async function send(request) {
    return sendRaw(JSON.stringify(request));
  }

  async function stop(signal = 'SIGTERM') {
    if (child.exitCode === null && child.signalCode === null) {
      child.kill(signal);
    }
    await exitPromise;
  }

  return { child, send, sendRaw, stop, exitPromise, stderr: () => stderr };
}

test('bundled Manifold JS/WASM kernel loads and caches the real module', TEST_TIMEOUT, async () => {
  const first = await ensureManifoldKernel();
  const second = await ensureManifoldKernel();
  assert.equal(first, second);
  assert.equal(typeof first.setup, 'function');
  assert.equal(typeof first.Manifold, 'function');
  assert.equal(typeof first.Manifold.ofMesh, 'function');
  assert.equal(typeof first.Mesh, 'function');
});

test('bundled kernel manifest pins version and file hashes', TEST_TIMEOUT, async () => {
  assert.equal(manifest.name, 'manifold');
  assert.equal(manifest.version, fixture.kernelVersion);
  assert.equal(manifest.version, '3.5.5');
  for (const [fileName, expected] of Object.entries(manifest.files)) {
    const bytes = fs.readFileSync(path.join(kernelDir, fileName));
    assert.equal(bytes.length, expected.bytes, `${fileName} byte size`);
    const sha256 = crypto.createHash('sha256').update(bytes).digest('hex');
    assert.equal(sha256, expected.sha256, `${fileName} SHA-256`);
  }
  assert.ok(fs.existsSync(path.join(kernelDir, 'bridge.html')));
  assert.ok(fs.existsSync(path.join(kernelDir, 'kernel_rpc.js')));
});

test('boolean operations match shared fixtures for unit, millimeter, translated, rotated, and seam-welded solids', TEST_TIMEOUT, async () => {
  const { expectations } = fixture;
  const groups = [
    {
      name: 'booleanUnit',
      meshA: 'box2',
      meshB: 'box2Shifted',
      expected: {
        UNION: expectations.booleanUnit.union,
        INTERSECT: expectations.booleanUnit.intersect,
        DIFFERENCE: expectations.booleanUnit.difference,
      },
      epsilon: 1e-6,
    },
    {
      name: 'mmScale',
      meshA: 'mmBoxA',
      meshB: 'mmBoxB',
      expected: {
        UNION: expectations.mmScale.union,
        INTERSECT: expectations.mmScale.intersect,
        DIFFERENCE: expectations.mmScale.difference,
      },
      epsilon: 1e-5,
    },
    {
      name: 'farTranslated',
      meshA: 'farBox2',
      meshB: 'farBox2Shifted',
      expected: { UNION: expectations.farTranslated.union },
      epsilon: 1e-3,
    },
    {
      name: 'rotatedBoxes',
      meshA: 'rotatedBoxA',
      meshB: 'rotatedBoxB',
      expected: {
        UNION: expectations.rotatedBoxes.union,
        INTERSECT: expectations.rotatedBoxes.intersect,
        DIFFERENCE: expectations.rotatedBoxes.difference,
      },
      epsilon: 1e-4,
    },
    {
      name: 'seamBox',
      meshA: 'seamBox1',
      meshB: 'box1ShiftedX',
      expected: { UNION: expectations.seamBox.unionWithAdjacent },
      epsilon: 1e-6,
    },
  ];

  assert.equal(meshFromFixture('seamBox1').vertices.length, 24 * 3, 'seam box must keep split face vertices');

  for (const group of groups) {
    const meshA = meshFromFixture(group.meshA);
    const meshB = meshFromFixture(group.meshB);
    for (const [operation, expected] of Object.entries(group.expected)) {
      const id = `${group.name}_${operation.toLowerCase()}`;
      const response = await executeKernelRequest({
        id,
        op: 'boolean',
        args: {
          operation,
          vertA: meshA.vertices,
          idxA: meshA.indices,
          vertB: meshB.vertices,
          idxB: meshB.indices,
        },
      });
      assertMeshResponse(response, expected, { id, epsilon: group.epsilon, label: id });
    }
  }
});

test('convexHull builds exact closed prisms from shared fixtures', TEST_TIMEOUT, async () => {
  const { hull } = fixture.expectations;
  const box1 = meshFromFixture('box1');
  const box1Shifted = meshFromFixture('box1ShiftedX');

  const twoBoxes = await executeKernelRequest({
    id: 'hull_boxes',
    op: 'convexHull',
    args: {
      vertA: box1.vertices,
      idxA: box1.indices,
      vertB: box1Shifted.vertices,
      idxB: box1Shifted.indices,
    },
  });
  assertMeshResponse(twoBoxes, hull.twoBoxes, { id: 'hull_boxes', epsilon: 1e-6, label: 'two-box hull' });

  const single = await executeKernelRequest({
    id: 'hull_single',
    op: 'convexHull',
    args: { vertA: box1.vertices, idxA: box1.indices },
  });
  assertMeshResponse(single, hull.singleBox, { id: 'hull_single', epsilon: 1e-6, label: 'single-box hull' });
});

test('splitByPlane returns closed halves for axis-aligned and rotated translated boxes and rejects a missed plane', TEST_TIMEOUT, async () => {
  const box2 = meshFromFixture('box2');
  const split = await executeKernelRequest({
    id: 'split_cube',
    op: 'splitByPlane',
    args: {
      vertA: box2.vertices,
      idxA: box2.indices,
      normal: [1, 0, 0],
      offset: 1,
    },
  });
  assert.equal(split.id, 'split_cube');
  assert.equal(split.ok, true, split.error);
  const positive = inspectMesh(split.vertices, split.indices);
  const negative = inspectMesh(split.secondaryVertices, split.secondaryIndices);
  assert.equal(positive.watertight, true, 'positive half must be closed');
  assert.equal(negative.watertight, true, 'negative half must be closed');
  assertClose(positive.volume, 4, 1e-6, 'positive half volume');
  assertClose(negative.volume, 4, 1e-6, 'negative half volume');
  assertClose(positive.area, 16, 1e-6, 'positive half area');
  assertClose(negative.area, 16, 1e-6, 'negative half area');
  assertClose(split.volumeUnits3, 4, 1e-6, 'positive reported volume');
  assertClose(split.areaUnits2, 16, 1e-6, 'positive reported area');

  const rotatedBox = meshFromFixture('rotatedBoxA');
  const { normal, offset, positive: expectedPositive, negative: expectedNegative } = fixture.expectations.rotatedSplit;
  const rotatedSplit = await executeKernelRequest({
    id: 'split_rotated',
    op: 'splitByPlane',
    args: {
      vertA: rotatedBox.vertices,
      idxA: rotatedBox.indices,
      normal,
      offset,
    },
  });
  assert.equal(rotatedSplit.id, 'split_rotated');
  assert.equal(rotatedSplit.ok, true, rotatedSplit.error);
  const rotatedPositive = inspectMesh(rotatedSplit.vertices, rotatedSplit.indices);
  const rotatedNegative = inspectMesh(rotatedSplit.secondaryVertices, rotatedSplit.secondaryIndices);
  assert.equal(rotatedPositive.watertight, true, 'rotated positive half must be closed');
  assert.equal(rotatedNegative.watertight, true, 'rotated negative half must be closed');
  assertClose(rotatedPositive.volume, expectedPositive.volumeUnits3, 1e-4, 'rotated positive volume');
  assertClose(rotatedPositive.area, expectedPositive.areaUnits2, 1e-4, 'rotated positive area');
  assertClose(rotatedNegative.volume, expectedNegative.volumeUnits3, 1e-4, 'rotated negative volume');
  assertClose(rotatedNegative.area, expectedNegative.areaUnits2, 1e-4, 'rotated negative area');

  const missed = await executeKernelRequest({
    id: 'split_missed',
    op: 'splitByPlane',
    args: {
      vertA: box2.vertices,
      idxA: box2.indices,
      normal: [1, 0, 0],
      offset: 5,
    },
  });
  assert.equal(missed.id, 'split_missed');
  assert.equal(missed.ok, false);
  assert.match(missed.error, /missed solid geometry/i);
});

test('smoothRefine closes cube and curved seam-sphere meshes and preserves shape', TEST_TIMEOUT, async () => {
  const box2 = meshFromFixture('box2');
  const cubeExpected = fixture.expectations.smooth.cube;
  const cube = await executeKernelRequest({
    id: 'smooth_cube',
    op: 'smoothRefine',
    args: {
      vertA: box2.vertices,
      idxA: box2.indices,
      subdivisions: cubeExpected.subdivisions,
      creaseAngleDeg: cubeExpected.creaseAngleDeg,
    },
  });
  const cubeMesh = assertMeshResponse(cube, cubeExpected, {
    id: 'smooth_cube',
    epsilon: 1e-5,
    label: 'smooth cube',
  });
  assert.equal(cubeMesh.triangleCount, cubeExpected.triangleCount);
  assert.ok(cubeMesh.vertexCount > 8, `expected more than 8 vertices, got ${cubeMesh.vertexCount}`);

  const seamSphere = meshFromFixture('seamSphere');
  const weldedSource = weldTestMesh(seamSphere.vertices, seamSphere.indices);
  const sourceMesh = inspectMesh(weldedSource.vertices, weldedSource.indices);
  assert.equal(sourceMesh.watertight, true, 'welded source seam sphere must be closed');
  const sphereExpected = fixture.expectations.smooth.sphere;
  const sphere = await executeKernelRequest({
    id: 'smooth_sphere',
    op: 'smoothRefine',
    args: {
      vertA: seamSphere.vertices,
      idxA: seamSphere.indices,
      subdivisions: sphereExpected.subdivisions,
      creaseAngleDeg: sphereExpected.creaseAngleDeg,
    },
  });
  assert.equal(sphere.id, 'smooth_sphere');
  assert.equal(sphere.ok, true, sphere.error);
  const sphereMesh = inspectMesh(sphere.vertices, sphere.indices);
  assert.equal(sphereMesh.watertight, true, 'smoothed curved mesh must be closed');
  assert.equal(sphereMesh.triangleCount, sphereExpected.triangleCount);
  assertClose(sphereMesh.volume, sourceMesh.volume, 1e-4, 'smoothed sphere volume versus source');
  assertClose(sphereMesh.area, sourceMesh.area, 1e-4, 'smoothed sphere area versus source');
  assert.ok(
    Math.abs(sphereMesh.volume - sphereExpected.analyticVolumeUnits3) / sphereExpected.analyticVolumeUnits3 <=
      sphereExpected.volumeToleranceFraction,
    `smoothed sphere volume ${sphereMesh.volume} is outside the analytic tolerance`,
  );
  assert.ok(
    Math.abs(sphereMesh.area - sphereExpected.analyticAreaUnits2) / sphereExpected.analyticAreaUnits2 <=
      sphereExpected.areaToleranceFraction,
    `smoothed sphere area ${sphereMesh.area} is outside the analytic tolerance`,
  );
  assertClose(sphere.volumeUnits3, sphereMesh.volume, 1e-6, 'reported smoothed sphere volume');
  assertClose(sphere.areaUnits2, sphereMesh.area, 1e-6, 'reported smoothed sphere area');
});

test('hollowShell matches analytic wall thickness and cavity size for several walls, plus fallback path and curved sphere', TEST_TIMEOUT, async () => {
  const box2 = meshFromFixture('box2');
  const { shell } = fixture.expectations;
  const side = shell.boxSideUnits;

  for (const wall of shell.walls) {
    const response = await executeKernelRequest({
      id: `shell_${wall.wallUnits}`,
      op: 'hollowShell',
      args: {
        vertA: box2.vertices,
        idxA: box2.indices,
        wallUnits: wall.wallUnits,
      },
    });
    const mesh = assertMeshResponse(response, wall, {
      id: `shell_${wall.wallUnits}`,
      epsilon: 2e-3,
      label: `shell wall ${wall.wallUnits}`,
    });
    const innerVertices = [];
    for (let i = 0; i < response.vertices.length; i += 3) {
      const x = response.vertices[i];
      const y = response.vertices[i + 1];
      const z = response.vertices[i + 2];
      if (x > 1e-3 && x < side - 1e-3 && y > 1e-3 && y < side - 1e-3 && z > 1e-3 && z < side - 1e-3) {
        innerVertices.push([x, y, z]);
      }
    }
    assert.ok(innerVertices.length >= 8, `expected inner cavity vertices for wall ${wall.wallUnits}`);
    for (let axis = 0; axis < 3; axis++) {
      const values = innerVertices.map((point) => point[axis]);
      const innerMin = Math.min(...values);
      const innerMax = Math.max(...values);
      assertClose(innerMin, wall.wallUnits, 1e-4, `wall ${wall.wallUnits} cavity min on axis ${axis}`);
      assertClose(innerMax, side - wall.wallUnits, 1e-4, `wall ${wall.wallUnits} cavity max on axis ${axis}`);
      assertClose(innerMax - innerMin, wall.cavitySpanUnits, 1e-4, `wall ${wall.wallUnits} cavity span`);
    }
    const cavitySpan = Math.max(...innerVertices.map((point) => point[0])) -
      Math.min(...innerVertices.map((point) => point[0]));
    const cavityVolume = cavitySpan ** 3;
    assertClose(cavityVolume, wall.cavityUnits3, 2e-3, `wall ${wall.wallUnits} cavity volume`);
    assertClose(mesh.volume + cavityVolume, side ** 3, 2e-3, `wall ${wall.wallUnits} outer volume conservation`);
  }

  const fallback = shell.fallbackTooThick;
  const fallbackResponse = await executeKernelRequest({
    id: 'shell_fallback',
    op: 'hollowShell',
    args: {
      vertA: box2.vertices,
      idxA: box2.indices,
      wallUnits: fallback.wallUnits,
    },
  });
  const fallbackMesh = assertMeshResponse(fallbackResponse, fallback, {
    id: 'shell_fallback',
    epsilon: 2e-3,
    label: 'shell fallback',
  });
  const fallbackInner = [];
  for (let i = 0; i < fallbackResponse.vertices.length; i += 3) {
    const x = fallbackResponse.vertices[i];
    const y = fallbackResponse.vertices[i + 1];
    const z = fallbackResponse.vertices[i + 2];
    if (x > 1e-3 && x < side - 1e-3 && y > 1e-3 && y < side - 1e-3 && z > 1e-3 && z < side - 1e-3) {
      fallbackInner.push([x, y, z]);
    }
  }
  assert.ok(fallbackInner.length >= 8, 'expected fallback cavity vertices');
  const fallbackSpan = Math.max(...fallbackInner.map((point) => point[0])) -
    Math.min(...fallbackInner.map((point) => point[0]));
  assertClose(fallbackSpan, fallback.cavitySpanUnits, 1e-4, 'fallback cavity span');
  assertClose(fallbackSpan ** 3, fallback.cavityUnits3, 2e-3, 'fallback cavity volume');
  assertClose(fallbackMesh.volume + fallback.cavityUnits3, side ** 3, 2e-3, 'fallback outer volume conservation');

  const seamSphere = meshFromFixture('seamSphere');
  const sphereExpected = shell.sphere;
  const sphereRequest = {
    id: 'shell_sphere',
    op: 'hollowShell',
    args: {
      vertA: seamSphere.vertices,
      idxA: seamSphere.indices,
      wallUnits: sphereExpected.wallUnits,
    },
  };
  const sphereResponse = await executeKernelRequest(sphereRequest);
  assert.equal(sphereResponse.id, 'shell_sphere');
  assert.equal(sphereResponse.ok, true, sphereResponse.error);
  const sphereMesh = inspectMesh(sphereResponse.vertices, sphereResponse.indices);
  assert.equal(sphereMesh.watertight, true, 'hollow sphere shell must be closed');
  assert.ok(
    sphereMesh.volume >= sphereExpected.minVolumeUnits3 &&
      sphereMesh.volume <= sphereExpected.maxVolumeUnits3,
    `hollow sphere shell volume ${sphereMesh.volume} outside expected range`,
  );
  assert.ok(
    Math.abs(sphereMesh.volume - sphereExpected.analyticVolumeUnits3) /
      sphereExpected.analyticVolumeUnits3 < 0.08,
    'hollow sphere shell must stay near the analytic volume',
  );
  assertClose(sphereResponse.volumeUnits3, sphereMesh.volume, 1e-6, 'reported sphere shell volume');
  assertClose(sphereResponse.areaUnits2, sphereMesh.area, 1e-6, 'reported sphere shell area');
});

test('invalid inputs return structured errors and the kernel recovers after each error', TEST_TIMEOUT, async () => {
  const box2 = meshFromFixture('box2');
  const box2Shifted = meshFromFixture('box2Shifted');
  const box1 = meshFromFixture('box1');
  const validBoolean = (id) => ({
    id,
    op: 'boolean',
    args: {
      operation: 'UNION',
      vertA: box2.vertices,
      idxA: box2.indices,
      vertB: box2Shifted.vertices,
      idxB: box2Shifted.indices,
    },
  });

  const badRequests = [
    { request: null, error: /unsupported kernel op/i },
    { request: { id: 'null_args', op: 'boolean', args: null }, error: /mesh buffers must be arrays/i },
    { request: { id: 'nested_vertices', op: 'boolean', args: { operation: 'UNION', vertA: [[0, 0, 0], [1, 0, 0], [1, 1, 0]], idxA: [0, 0, 0], vertB: box2.vertices, idxB: box2.indices } }, error: /finite/i },
    { request: { id: 'bad_vertex_count', op: 'boolean', args: { operation: 'UNION', vertA: [0, 0], idxA: [0, 0, 0], vertB: box2.vertices, idxB: box2.indices } }, error: /xyz triples/i },
    { request: { id: 'bad_index_count', op: 'boolean', args: { operation: 'UNION', vertA: box2.vertices, idxA: [0, 1], vertB: box2.vertices, idxB: box2.indices } }, error: /whole triangles/i },
    { request: { id: 'negative_index', op: 'boolean', args: { operation: 'UNION', vertA: box2.vertices, idxA: [-1, 0, 1], vertB: box2.vertices, idxB: box2.indices } }, error: /out of range/i },
    { request: { id: 'out_of_range_index', op: 'boolean', args: { operation: 'UNION', vertA: box2.vertices, idxA: [0, 1, 99], vertB: box2.vertices, idxB: box2.indices } }, error: /out of range/i },
    { request: { id: 'fractional_index', op: 'boolean', args: { operation: 'UNION', vertA: box2.vertices, idxA: [0, 1, 1.5], vertB: box2.vertices, idxB: box2.indices } }, error: /out of range/i },
    { request: { id: 'string_index', op: 'boolean', args: { operation: 'UNION', vertA: box2.vertices, idxA: ['0', 1, 2], vertB: box2.vertices, idxB: box2.indices } }, error: /out of range/i },
    { request: { id: 'nan_vertex', op: 'boolean', args: { operation: 'UNION', vertA: [Number.NaN, ...box2.vertices.slice(1)], idxA: box2.indices, vertB: box2.vertices, idxB: box2.indices } }, error: /finite/i },
    { request: { id: 'infinite_vertex', op: 'boolean', args: { operation: 'UNION', vertA: [Number.POSITIVE_INFINITY, ...box2.vertices.slice(1)], idxA: box2.indices, vertB: box2.vertices, idxB: box2.indices } }, error: /finite/i },
    { request: { id: 'unknown_bool', op: 'boolean', args: { operation: 'XOR', vertA: box2.vertices, idxA: box2.indices, vertB: box2.vertices, idxB: box2.indices } }, error: /unknown boolean operation/i },
    { request: { id: 'unknown_op', op: 'filletEverything', args: {} }, error: /unsupported kernel op/i },
    { request: { id: 'empty_bool', op: 'boolean', args: { operation: 'UNION', vertA: [], idxA: [], vertB: [], idxB: [] } }, error: /empty input mesh buffers/i },
    { request: { id: 'empty_difference', op: 'boolean', args: { operation: 'DIFFERENCE', vertA: box1.vertices, idxA: box1.indices, vertB: box1.vertices, idxB: box1.indices } }, error: /empty mesh/i },
    { request: { id: 'bad_normal_length', op: 'splitByPlane', args: { vertA: box1.vertices, idxA: box1.indices, normal: [1, 0], offset: 0.5 } }, error: /normal/i },
    { request: { id: 'zero_normal', op: 'splitByPlane', args: { vertA: box1.vertices, idxA: box1.indices, normal: [0, 0, 0], offset: 0.5 } }, error: /non-zero/i },
    { request: { id: 'nan_normal', op: 'splitByPlane', args: { vertA: box1.vertices, idxA: box1.indices, normal: [1, Number.NaN, 0], offset: 0.5 } }, error: /finite/i },
    { request: { id: 'infinite_offset', op: 'splitByPlane', args: { vertA: box1.vertices, idxA: box1.indices, normal: [1, 0, 0], offset: Number.POSITIVE_INFINITY } }, error: /finite/i },
    { request: { id: 'zero_wall', op: 'hollowShell', args: { vertA: box1.vertices, idxA: box1.indices, wallUnits: 0 } }, error: /wallunits/i },
    { request: { id: 'nan_wall', op: 'hollowShell', args: { vertA: box1.vertices, idxA: box1.indices, wallUnits: Number.NaN } }, error: /wallunits/i },
    { request: { id: 'bad_subdivisions', op: 'smoothRefine', args: { vertA: box1.vertices, idxA: box1.indices, subdivisions: Number.POSITIVE_INFINITY } }, error: /subdivisions/i },
    { request: { id: 'bad_crease', op: 'smoothRefine', args: { vertA: box1.vertices, idxA: box1.indices, creaseAngleDeg: Number.NaN } }, error: /crease/i },
    { request: { id: 'partial_hull', op: 'convexHull', args: { vertA: box1.vertices, idxA: box1.indices, vertB: box1.vertices } }, error: /arrays/i },
  ];

  for (const { request, error } of badRequests) {
    const response = await executeKernelRequest(request);
    assert.equal(response.ok, false, `expected failure for ${JSON.stringify(request)}`);
    assert.equal(typeof response.error, 'string');
    assert.ok(response.error.length > 0, 'error must not be empty');
    assert.match(response.error, error, `error for ${JSON.stringify(request)}`);
    if (request && request.id !== undefined) {
      assert.equal(response.id, String(request.id));
    } else {
      assert.equal(response.id, '');
    }

    const recovery = await executeKernelRequest(validBoolean('recovery_after_error'));
    assertMeshResponse(
      recovery,
      fixture.expectations.booleanUnit.union,
      { id: 'recovery_after_error', epsilon: 1e-6, label: 'recovery after error' },
    );
  }
});

test('bridge process handles malformed JSON, wrong IDs, bad inputs, crash, and restart', TEST_TIMEOUT, async () => {
  const box2 = meshFromFixture('box2');
  const box2Shifted = meshFromFixture('box2Shifted');
  const boolArgs = {
    operation: 'UNION',
    vertA: box2.vertices,
    idxA: box2.indices,
    vertB: box2Shifted.vertices,
    idxB: box2Shifted.indices,
  };

  const first = startKernelBridge();
  let second = null;
  try {
    const malformed = await first.sendRaw('{not valid json');
    assert.equal(malformed.id, '');
    assert.equal(malformed.ok, false);
    assert.match(malformed.error, /invalid json request/i);

    const numericId = await first.send({ id: 123, op: 'boolean', args: boolArgs });
    assert.equal(numericId.id, '123');
    assert.equal(numericId.ok, true, numericId.error);
    assertClose(numericId.volumeUnits3, 15, 1e-6, 'numeric-id bridge union volume');

    const badIndices = await first.send({
      id: 'bridge_bad_indices',
      op: 'boolean',
      args: { ...boolArgs, idxA: [0, 1, 99] },
    });
    assert.equal(badIndices.id, 'bridge_bad_indices');
    assert.equal(badIndices.ok, false);
    assert.match(badIndices.error, /out of range/i);

    const afterBad = await first.send({ id: 'bridge_after_bad', op: 'boolean', args: boolArgs });
    assert.equal(afterBad.id, 'bridge_after_bad');
    assert.equal(afterBad.ok, true, afterBad.error);
    assertClose(afterBad.volumeUnits3, 15, 1e-6, 'bridge recovery volume');

    const overflowRaw = JSON.stringify({ id: 'bridge_overflow', op: 'boolean', args: boolArgs })
      .replace(`"vertA":[${box2.vertices[0]}`, '"vertA":[1e999');
    const overflow = await first.sendRaw(overflowRaw);
    assert.equal(overflow.id, 'bridge_overflow');
    assert.equal(overflow.ok, false);
    assert.match(overflow.error, /finite/i);
    assert.equal((await first.send({ id: 'bridge_after_overflow', op: 'boolean', args: boolArgs })).ok, true);

    first.child.kill('SIGKILL');
    const exit = await first.exitPromise;
    assert.ok(exit.code !== 0 || exit.signal !== null, 'killed bridge must report a signal or exit code');

    second = startKernelBridge();
    const restarted = await second.send({ id: 'bridge_restarted', op: 'boolean', args: boolArgs });
    assert.equal(restarted.id, 'bridge_restarted');
    assert.equal(restarted.ok, true, restarted.error);
    assertClose(restarted.volumeUnits3, 15, 1e-6, 'restarted bridge volume');
  } finally {
    await first.stop().catch(() => {});
    if (second) await second.stop().catch(() => {});
  }
});

test('repeated and concurrent requests keep request IDs and memory bounded', TEST_TIMEOUT, async () => {
  const box2 = meshFromFixture('box2');
  const box2Shifted = meshFromFixture('box2Shifted');
  const box1 = meshFromFixture('box1');
  const box1Shifted = meshFromFixture('box1ShiftedX');
  const { concurrency, booleanUnit, hull } = fixture.expectations;

  const requestFor = (id, index) => {
    const variant = index % 4;
    if (variant === 0) {
      return {
        request: {
          id,
          op: 'boolean',
          args: { operation: 'UNION', vertA: box2.vertices, idxA: box2.indices, vertB: box2Shifted.vertices, idxB: box2Shifted.indices },
        },
        expected: booleanUnit.union,
        epsilon: 1e-6,
      };
    }
    if (variant === 1) {
      return {
        request: {
          id,
          op: 'boolean',
          args: { operation: 'DIFFERENCE', vertA: box2.vertices, idxA: box2.indices, vertB: box2Shifted.vertices, idxB: box2Shifted.indices },
        },
        expected: booleanUnit.difference,
        epsilon: 1e-6,
      };
    }
    if (variant === 2) {
      return {
        request: {
          id,
          op: 'boolean',
          args: { operation: 'INTERSECT', vertA: box2.vertices, idxA: box2.indices, vertB: box2Shifted.vertices, idxB: box2Shifted.indices },
        },
        expected: booleanUnit.intersect,
        epsilon: 1e-6,
      };
    }
    return {
      request: {
        id,
        op: 'convexHull',
        args: { vertA: box1.vertices, idxA: box1.indices, vertB: box1Shifted.vertices, idxB: box1Shifted.indices },
      },
      expected: hull.twoBoxes,
      epsilon: 1e-6,
    };
  };

  for (let i = 0; i < 20; i++) {
    const { request, expected } = requestFor(`warmup_${i}`, i);
    const response = await executeKernelRequest(request);
    assertMeshResponse(response, expected, { id: request.id, epsilon: 1e-6, label: request.id });
  }

  if (typeof global.gc === 'function') global.gc();
  const before = process.memoryUsage();

  for (let i = 0; i < concurrency.repeatedOperations; i++) {
    const { request, expected } = requestFor(`repeat_${i}`, i);
    const response = await executeKernelRequest(request);
    assertMeshResponse(response, expected, { id: request.id, epsilon: 1e-6, label: request.id });
  }

  const concurrentJobs = [];
  for (let i = 0; i < concurrency.concurrentRequests; i++) {
    const job = requestFor(`concurrent_${i}`, i);
    concurrentJobs.push(
      executeKernelRequest(job.request).then((response) => ({ ...job, response })),
    );
  }
  const concurrentResults = await Promise.all(concurrentJobs);
  for (const { request, expected, response } of concurrentResults) {
    assertMeshResponse(response, expected, { id: request.id, epsilon: 1e-6, label: request.id });
  }

  if (typeof global.gc === 'function') global.gc();
  const after = process.memoryUsage();
  const heapGrowth = after.heapUsed - before.heapUsed;
  const bufferGrowth = (after.arrayBuffers ?? 0) - (before.arrayBuffers ?? 0);
  const externalGrowth = after.external - before.external;
  const rssGrowth = after.rss - before.rss;
  assert.ok(heapGrowth <= concurrency.memoryBoundBytes, `JS heap grew by ${heapGrowth} bytes`);
  assert.ok(bufferGrowth <= concurrency.memoryBoundBytes, `array buffers grew by ${bufferGrowth} bytes`);
  assert.ok(externalGrowth <= concurrency.memoryBoundBytes, `external memory grew by ${externalGrowth} bytes`);
  assert.ok(rssGrowth <= concurrency.memoryBoundBytes * 8, `RSS grew by ${rssGrowth} bytes`);
});

test('ensureManifoldKernel retries after a missing or corrupt wasm file is fixed', TEST_TIMEOUT, async () => {
  const tempDirs = [];
  const makeTempKernel = (label) => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), `formia-kernel-${label}-`));
    tempDirs.push(dir);
    fs.writeFileSync(path.join(dir, 'package.json'), '{"type":"module"}\n');
    fs.copyFileSync(path.join(kernelDir, 'kernel_rpc.js'), path.join(dir, 'kernel_rpc.js'));
    fs.copyFileSync(path.join(kernelDir, 'manifold.js'), path.join(dir, 'manifold.js'));
    return dir;
  };
  const importKernel = async (dir) => {
    const url = pathToFileURL(path.join(dir, 'kernel_rpc.js')).href;
    return import(url);
  };

  try {
    const missingDir = makeTempKernel('missing');
    const missingKernel = await importKernel(missingDir);
    await assert.rejects(
      () => missingKernel.ensureManifoldKernel(),
      /wasm|file|fetch|module|abort|failed/i,
      'missing wasm must fail to load',
    );
    fs.copyFileSync(path.join(kernelDir, 'manifold.wasm'), path.join(missingDir, 'manifold.wasm'));
    const recoveredMissing = await missingKernel.ensureManifoldKernel();
    assert.equal(typeof recoveredMissing.setup, 'function');
    assert.equal(typeof recoveredMissing.Manifold, 'function');
    const box1 = meshFromFixture('box1');
    const box1Shifted = meshFromFixture('box1ShiftedX');
    const missingResult = await missingKernel.executeKernelRequest({
      id: 'after_missing_fix',
      op: 'boolean',
      args: {
        operation: 'UNION',
        vertA: box1.vertices,
        idxA: box1.indices,
        vertB: box1Shifted.vertices,
        idxB: box1Shifted.indices,
      },
    });
    assertMeshResponse(missingResult, fixture.expectations.seamBox.unionWithAdjacent, {
      id: 'after_missing_fix',
      epsilon: 1e-6,
      label: 'kernel after missing wasm fix',
    });

    const corruptDir = makeTempKernel('corrupt');
    fs.writeFileSync(path.join(corruptDir, 'manifold.wasm'), Buffer.from('corrupt wasm bytes'));
    const corruptKernel = await importKernel(corruptDir);
    await assert.rejects(
      () => corruptKernel.ensureManifoldKernel(),
      /wasm|magic|version|compile|module|abort|failed/i,
      'corrupt wasm must fail to load',
    );
    fs.copyFileSync(path.join(kernelDir, 'manifold.wasm'), path.join(corruptDir, 'manifold.wasm'));
    const recoveredCorrupt = await corruptKernel.ensureManifoldKernel();
    assert.equal(typeof recoveredCorrupt.setup, 'function');
    assert.equal(typeof recoveredCorrupt.Manifold, 'function');
    const corruptResult = await corruptKernel.executeKernelRequest({
      id: 'after_corrupt_fix',
      op: 'boolean',
      args: {
        operation: 'UNION',
        vertA: box1.vertices,
        idxA: box1.indices,
        vertB: box1Shifted.vertices,
        idxB: box1Shifted.indices,
      },
    });
    assertMeshResponse(corruptResult, fixture.expectations.seamBox.unionWithAdjacent, {
      id: 'after_corrupt_fix',
      epsilon: 1e-6,
      label: 'kernel after corrupt wasm fix',
    });
  } finally {
    for (const dir of tempDirs) {
      fs.rmSync(dir, { recursive: true, force: true });
    }
  }
});
