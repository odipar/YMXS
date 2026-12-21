#!/usr/bin/env node
// A tool of ymxs.wasm on the command line, under Node (doc/tools.md 13):
//
//   node ymxs-node.mjs ymxs-json-to-csv -silent < tune.ymxs > tune.csv
//
// Standard input, standard output, standard error and the exit code are
// those of the process. ymxs.wasm is read from the directory of this file.

import { readFileSync } from "node:fs";
import { run } from "./ymxs-wasi.js";

const [tool = "", ...flags] = process.argv.slice(2);
const chunks = [];
if (!process.stdin.isTTY) {
  for await (const chunk of process.stdin) {
    chunks.push(chunk);
  }
}
const module = await WebAssembly.compile(readFileSync(new URL("./ymxs.wasm", import.meta.url)));
const result = await run(module, tool, flags, Buffer.concat(chunks),
  (chunk) => process.stderr.write(chunk));
process.stdout.write(result.output);
process.exitCode = result.exitCode;
