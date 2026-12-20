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

for await (const line of lines) {
  const trimmed = line.trim();
  if (!trimmed) continue;

  let request;
  try {
    request = JSON.parse(trimmed);
  } catch (err) {
    process.stdout.write(
      JSON.stringify({
        id: '',
        ok: false,
        error: 'Invalid JSON request: ' + String(err),
      }) + '\n',
    );
    continue;
  }

  const response = await executeKernelRequest(request);
  process.stdout.write(JSON.stringify(response) + '\n');
}
