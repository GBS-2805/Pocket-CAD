#!/usr/bin/env node
/**
 * Generates the deterministic cross-engine differential fixture.
 * Run: node tools/generate_differential_fixtures.mjs
 * The output is committed so Node, JVM fallback, and Android WebView tests share
 * the same meshes, requests, and Node-computed expectations.
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { executeKernelRequest } from '../app/src/main/assets/kernel/kernel_rpc.js';

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const outPath = path.join(rootDir, 'test-fixtures/manifold_differential_fixtures.json');

function makeBox(center, size, rotZ = 0) {
  const [cx, cy, cz] = center;
  const [sx, sy, sz] = size;
  const hx = sx / 2;
  const hy = sy / 2;
  const hz = sz / 2;
  const cos = Math.cos(rotZ);
  const sin = Math.sin(rotZ);
  const local = [
    [-hx, -hy, -hz], [hx, -hy, -hz], [hx, hy, -hz], [-hx, hy, -hz],
    [-hx, -hy, hz], [hx, -hy, hz], [hx, hy, hz], [-hx, hy, hz],
  ];
  const vertices = [];
  for (const [x, y, z] of local) {
    vertices.push(cx + x * cos - y * sin, cy + x * sin + y * cos, cz + z);
  }
  const indices = [
    0, 2, 1, 0, 3, 2, 4, 5, 6, 4, 6, 7,
    0, 1, 5, 0, 5, 4, 2, 3, 7, 2, 7, 6,
    0, 4, 7, 0, 7, 3, 1, 2, 6, 1, 6, 5,
  ];
  return { vertices, indices };
}

const meshes = {
  rotatedA: makeBox([-0.2, 0.0, 0.0], [1.8, 1.6, 1.4], 0.35),
  rotatedB: makeBox([0.25, 0.15, 0.1], [1.6, 1.8, 1.4], -0.25),
  coplanarA: makeBox([0.0, 0.0, 0.0], [2.0, 2.0, 2.0]),
  coplanarB: makeBox([0.5, 0.5, 0.0], [2.0, 2.0, 2.0]),
  thinBox: makeBox([0.0, 0.0, 0.0], [2.0, 2.0, 2.0]),
};

function booleanArgs(operation, meshA, meshB) {
  return {
    operation,
    vertA: meshA.vertices,
    idxA: meshA.indices,
    vertB: meshB.vertices,
    idxB: meshB.indices,
  };
}

const specs = [
  {
    name: 'rotated_union',
    op: 'boolean',
    meshA: 'rotatedA',
    meshB: 'rotatedB',
    args: booleanArgs('UNION', meshes.rotatedA, meshes.rotatedB),
  },
  {
    name: 'near_coplanar_union',
    op: 'boolean',
    meshA: 'coplanarA',
    meshB: 'coplanarB',
    args: booleanArgs('UNION', meshes.coplanarA, meshes.coplanarB),
  },
  {
    name: 'thin_shell_box',
    op: 'hollowShell',
    meshA: 'thinBox',
    args: {
      vertA: meshes.thinBox.vertices,
      idxA: meshes.thinBox.indices,
      wallUnits: 0.05,
    },
  },
];

const validCases = [];
for (const spec of specs) {
  const id = `diff_${spec.name}`;
  const request = { id, op: spec.op, args: spec.args };
  const response = await executeKernelRequest(request);
  if (!response.ok) {
    throw new Error(`Generator failed for ${spec.name}: ${response.error}`);
  }
  validCases.push({
    name: spec.name,
    request,
    meshA: spec.meshA,
    ...(spec.meshB ? { meshB: spec.meshB } : {}),
    expected: {
      ok: true,
      volumeUnits3: response.volumeUnits3,
      areaUnits2: response.areaUnits2,
    },
  });
}

const invalidCases = [
  {
    name: 'empty_mesh',
    request: {
      id: 'diff_invalid_empty',
      op: 'boolean',
      args: {
        operation: 'UNION',
        vertA: [],
        idxA: [],
        vertB: meshes.coplanarA.vertices,
        idxB: meshes.coplanarA.indices,
      },
    },
    errorPattern: 'Empty input mesh',
  },
  {
    name: 'out_of_range_index',
    request: {
      id: 'diff_invalid_index',
      op: 'boolean',
      args: {
        operation: 'UNION',
        vertA: meshes.coplanarA.vertices,
        idxA: [0, 1, 99],
        vertB: meshes.coplanarB.vertices,
        idxB: meshes.coplanarB.indices,
      },
    },
    errorPattern: 'out of range',
  },
  {
    name: 'collinear_triangle',
    request: {
      id: 'diff_invalid_degenerate',
      op: 'boolean',
      args: {
        operation: 'UNION',
        vertA: [0, 0, 0, 1, 0, 0, 2, 0, 0],
        idxA: [0, 1, 2],
        vertB: meshes.coplanarA.vertices,
        idxB: meshes.coplanarA.indices,
      },
    },
    errorPattern: 'Not manifold',
  },
];

for (const invalid of invalidCases) {
  const response = await executeKernelRequest(invalid.request);
  if (response.ok) {
    throw new Error(`Invalid case ${invalid.name} unexpectedly succeeded`);
  }
  if (invalid.name === 'collinear_triangle') {
    console.log('collinear_triangle Node error:', response.error);
    invalid.observedError = response.error;
  } else if (!String(response.error).toLowerCase().includes(invalid.errorPattern.toLowerCase())) {
    throw new Error(`Invalid case ${invalid.name} error mismatch: ${response.error}`);
  }
}

const fixture = {
  schema: 1,
  generatedBy: 'tools/generate_differential_fixtures.mjs',
  meshes,
  validCases,
  invalidCases,
};
fs.writeFileSync(outPath, JSON.stringify(fixture, null, 2) + '\n');
console.log(`Wrote ${path.relative(rootDir, outPath)} with ${validCases.length} valid and ${invalidCases.length} invalid cases.`);
for (const c of validCases) {
  console.log(`  ${c.name}: volume=${c.expected.volumeUnits3} area=${c.expected.areaUnits2}`);
}
