// Runs one of the content tools in backend/src/test/java/com/shardbound/tools (they are never in the jar):
//   node scripts/tool.mjs content.ContentCli check
// The tool runs in backend/; its exit code becomes this script's.
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import readline from 'node:readline';

const [main, ...toolArgs] = process.argv.slice(2);
const backend = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'backend');
const windows = process.platform === 'win32';
const wrapper = path.join(backend, windows ? 'mvnw.cmd' : 'mvnw');
const args = [
  '-q', 'spring-boot:test-run',
  `-Dspring-boot.run.main-class=com.shardbound.tools.${main}`,
  `-Dspring-boot.run.arguments=${toolArgs.join(' ')}`,
  '-Dspring-boot.run.jvmArguments=-Dstdout.encoding=UTF-8',
  '-Dspring-boot.run.optimizedLaunch=false', // it would switch off the compiler the simulator needs
];
// On Windows a .cmd needs a shell, and the whole command goes in as one quoted string (as in dev-backend.mjs)
const options = { cwd: backend, stdio: ['inherit', 'pipe', 'inherit'] };
const child = windows
  ? spawn(`"${wrapper}" ${args.map((a) => `"${a}"`).join(' ')}`, { ...options, shell: true })
  : spawn(wrapper, args, options);

// When a tool reports a failure through its exit code, Maven adds a page about itself: leave that out
let toolFailed = false;
readline.createInterface({ input: child.stdout }).on('line', (line) => {
  toolFailed ||= /^\[ERROR\].*Process terminated with exit code/.test(line);
  if (!toolFailed) {
    console.log(line);
  }
});
child.on('close', (code) => process.exit(code ?? 1));
