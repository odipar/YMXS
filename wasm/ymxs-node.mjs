#!/usr/bin/env node
// Runs a tool of ymxs.wasm from the command line, under Node (doc/tools.md
// 13):
//
//   node ymxs-node.mjs ymxs-json-to-csv -silent < tune.ymxs > tune.csv
//
// ymxs.wasm must be in the directory of this file.

import { readFileSync, readSync } from "node:fs";
import { run } from "./ymxs-wasi.js";

const [tool = "", ...flags] = process.argv.slice(2);

/** Reads all of standard input. ymxs-wasi.js calls this at the first read of
 *  the tool, so -help and an invalid argument end before it. */
function standardInput() {
  const chunks = [];
  for (;;) {
    const chunk = Buffer.alloc(65536);
    let length = 0;
    try {
      length = readSync(0, chunk);
    } catch (error) {
      if (error.code === "EAGAIN") {
        // a non-blocking pipe or terminal that is empty now
        Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 10);
        continue;
      }
      // Windows reports the end of a pipe as an error
      if (error.code !== "EOF") {
        throw error;
      }
    }
    if (length === 0) {
      return Buffer.concat(chunks);
    }
    chunks.push(chunk.subarray(0, length));
  }
}

const module = await WebAssembly.compile(readFileSync(new URL("./ymxs.wasm", import.meta.url)));
const result = await run(module, tool, flags, standardInput,
  (chunk) => process.stderr.write(chunk));
process.exitCode = result.exitCode;
process.stdout.on("error", () => {
  process.stderr.write(`${tool}: cannot write standard output\n`);
  process.exitCode = 2;
});
process.stdout.write(result.output);
