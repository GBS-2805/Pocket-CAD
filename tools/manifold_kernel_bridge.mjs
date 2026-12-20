import readline from 'node:readline';
import {
  ensureManifoldKernel,
  executeKernelRequest,
} from '../app/src/main/assets/kernel/kernel_rpc.js';

await ensureManifoldKernel();

const lines = readline.createInterface({
  input: process.stdin,
  crlfDelay: Infinity,
});

function writeResponse(response) {
  process.stdout.write(JSON.stringify(response) + '\n');
}

for await (const line of lines) {
  const trimmed = line.trim();
  if (!trimmed) continue;

  let request;
  try {
    request = JSON.parse(trimmed);
  } catch (err) {
    writeResponse({
      id: '',
      ok: false,
      error: 'Invalid JSON request: ' + String(err),
    });
    continue;
  }

  try {
    const response = await executeKernelRequest(request);
    writeResponse(response);
  } catch (err) {
    const id = request && request.id !== undefined ? String(request.id) : '';
    writeResponse({
      id,
      ok: false,
      error: String(err && err.message ? err.message : err),
    });
  }
}
