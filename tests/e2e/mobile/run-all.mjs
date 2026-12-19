// 顺序运行全部移动端触控回归流程。用法：node tests/e2e/mobile/run-all.mjs [flowPrefix...]
// 例：node tests/e2e/mobile/run-all.mjs 02 05   （只跑 02-services / 05-files）
import { readdirSync, mkdirSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const outDir = process.env.JB_OUT || 'D:/develop/jarboot-packtest/bizmobile/logs/e2e-mobile';
mkdirSync(outDir, { recursive: true });
const prefixes = process.argv.slice(2);
const flows = readdirSync(here).filter(f => /^\d\d-.*\.mjs$/.test(f) && (!prefixes.length || prefixes.some(p => f.startsWith(p)))).sort();

const summary = [];
for (const f of flows) {
  const name = f.replace(/\.mjs$/, '');
  const log = join(outDir, `${name}.run.log`);
  console.log(`\n######## ${name} ########`);
  const t0 = Date.now();
  const r = spawnSync(process.execPath, [join(here, f)], { encoding: 'utf8', timeout: 15 * 60 * 1000, maxBuffer: 64 * 1024 * 1024 });
  const out = (r.stdout || '') + (r.stderr || '');
  process.stdout.write(out);
  const m = out.match(/#### [\w-]+: PASS=(\d+) FAIL=(\d+)/);
  summary.push({ name, pass: m ? Number(m[1]) : 0, fail: m ? Number(m[2]) : -1, secs: ((Date.now() - t0) / 1000).toFixed(0), status: r.status });
}
console.log('\n================ SUMMARY ================');
let tp = 0, tf = 0;
for (const s of summary) { tp += s.pass; tf += Math.max(s.fail, 0); console.log(`${s.name.padEnd(16)} PASS=${String(s.pass).padStart(2)} FAIL=${String(s.fail).padStart(2)}  ${s.secs}s  exit=${s.status}`); }
console.log(`TOTAL PASS=${tp} FAIL=${tf}`);
process.exitCode = tf > 0 || summary.some(s => s.status !== 0) ? 1 : 0;
