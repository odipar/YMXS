// Tests wasm/ymxs.js under Node (doc/tools.md 13.4), first as Node loads it,
// and then as a page does. For the page a thread of worker_threads takes the
// place of the Web Worker, with the same self, postMessage and fetch.
// WasmTest runs this file, and builds the directory in YMXS_LIBRARY, with the
// scripts and the module:
//
//   YMXS_LIBRARY=dist/wasm node --test src/test/js/ymxs.test.mjs

import assert from "node:assert/strict";
import { mkdtemp, readFile, rm, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { after, test } from "node:test";
import { pathToFileURL } from "node:url";
import { Worker as Thread } from "node:worker_threads";

const library = pathToFileURL(join(resolve(process.env.YMXS_LIBRARY ?? "dist/wasm"), "ymxs.js")).href;
const json = await readFile("doc/tunes/warnings.json");
const text = (bytes) => new TextDecoder().decode(bytes);

const scratch = await mkdtemp(join(tmpdir(), "ymxs-page-"));
after(() => rm(scratch, { recursive: true, force: true }));
const prelude = join(scratch, "prelude.mjs");
await writeFile(prelude, `
import { parentPort, workerData } from "node:worker_threads";
import { readFile } from "node:fs/promises";
globalThis.self = globalThis;
globalThis.postMessage = (message, transfer) => parentPort.postMessage(message, transfer);
globalThis.fetch = async (url) => new Response(await readFile(new URL(url)));
const early = [];
parentPort.on("message", (data) => (self.onmessage ? self.onmessage({ data }) : early.push(data)));
await import(workerData);
early.forEach((data) => self.onmessage({ data }));
`);

let started = 0;
class PageWorker {
  constructor(script) {
    started++;
    this.thread = new Thread(pathToFileURL(prelude), { workerData: String(script) });
    this.thread.on("message", (data) => this.onmessage?.({ data }));
    this.thread.on("error", (error) => this.onerror?.(error));
    // with a listener the thread would keep the process running
    this.thread.unref();
  }
  postMessage(message) {
    this.thread.postMessage(message);
  }
  terminate() {
    this.thread.terminate();
  }
}

const node = await import(library);
// the query makes Node load the library a second time, for the page
const page = await import(library + "?page");
const places = [["Node", node, undefined], ["a page", page, PageWorker]];

for (const [place, { run }, worker] of places) {
  const within = (name, body) => test(`${place}: ${name}`, async () => {
    globalThis.Worker = worker;
    // the thread of the worker does not keep the process running, so this
    // does
    const alive = setInterval(() => {}, 1000);
    try {
      await body();
    } finally {
      clearInterval(alive);
      delete globalThis.Worker;
    }
  });

  within("a tune converts to CSV and back, each line of the report once", async () => {
    const lines = [];
    const csv = await run("ymxs-json-to-csv", [], json, { onReport: (line) => lines.push(line) });
    assert.equal(csv.exitCode, 0);
    assert.equal(lines.join("\n") + "\n", csv.report);
    assert.equal(lines.length, 8);
    assert.match(lines[0], /^ymxs-json-to-csv: warning: row 2: Timer B /);
    assert.match(lines[7], /^ymxs-json-to-csv: 1 tune, 8 rows, /);
    const back = await run("ymxs-csv-to-json", ["-silent"], csv.output);
    const again = await run("ymxs-json-to-csv", ["-silent"], back.output);
    assert.equal(text(again.output), text(csv.output));
  });

  within("each form of input reads the same", async () => {
    const forms = [text(json), json, json.buffer.slice(json.byteOffset, json.byteOffset + json.length),
      Array.from(json)];
    for (const form of forms) {
      assert.equal(text((await run("ymxs-check", ["-silent"], form)).output), text(json));
    }
  });

  within("a buffer that changes after the call does not change the run", async () => {
    for (const copy of [new Uint8Array(json), new Uint8Array(json).buffer, Buffer.from(json)]) {
      const result = run("ymxs-check", ["-silent"], copy);
      new Uint8Array(copy.buffer ?? copy, copy.byteOffset ?? 0, copy.byteLength).fill(0);
      assert.equal(text((await result).output), text(json));
    }
  });

  within("an error in the input and a wrong call are exit codes", async () => {
    const wrong = await run("ymxs-check", [], "x");
    assert.deepEqual([wrong.exitCode, wrong.output.length], [1, 0]);
    assert.match(wrong.report, /^ymxs-check: this is not JSON: /);
    assert.equal((await run("ymxs-check", ["-zz"], json)).exitCode, 2);
    const tool = await run("ymxs-play");
    assert.equal(tool.exitCode, 2);
    assert.match(tool.report, /^ymxs: the first argument is the name of a tool: ym-to-ymxs, /);
  });

  within("calls run in the order they are made", async () => {
    const order = [];
    await Promise.all(["ymxs-json-to-csv", "ymxs-check", "ymxs-merge"].map(async (tool) => {
      await run(tool, ["-silent"], json);
      order.push(tool);
    }));
    assert.deepEqual(order, ["ymxs-json-to-csv", "ymxs-check", "ymxs-merge"]);
  });

  within("a run stopped before its start rejects, and the next one runs", async () => {
    const first = run("ymxs-check", ["-silent"], json);
    const stopped = run("ymxs-check", [], json, { signal: AbortSignal.abort() });
    const next = run("ymxs-check", ["-silent"], json);
    await assert.rejects(stopped, { name: "AbortError" });
    assert.equal((await first).exitCode, 0);
    assert.equal((await next).exitCode, 0);
  });
}

test("a page: a signal stops the run in progress, and the next one has another worker", async () => {
  globalThis.Worker = PageWorker;
  const alive = setInterval(() => {}, 1000);
  try {
    const before = started;
    const stop = new AbortController();
    await assert.rejects(page.run("ymxs-json-to-csv", [], json,
      { signal: stop.signal, onReport: () => stop.abort() }), { name: "AbortError" });
    assert.equal((await page.run("ymxs-check", ["-silent"], json)).exitCode, 0);
    assert.equal(started, before + 1);
  } finally {
    clearInterval(alive);
    delete globalThis.Worker;
  }
});
