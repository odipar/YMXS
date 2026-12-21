# YMXS tools in a web page or Node

`ymxs.js` runs the five [YMXS tools][tools] from one WebAssembly module.
From the repository root, build the module with the scripts beside it.

```bash
TARGETS=wasm release/publish.sh
```

`dist/wasm` is then the library, and `dist/release` has it as a zip.

[tools]: https://github.com/odipar/YMXS/blob/main/doc/tools.md#2-the-five-tools

## In a page

Copy the directory to `ymxs/` beside the page and serve both over HTTP.
This converts a tune a reader selects to CSV.

```html
<input type="file" id="tune">
<pre id="report"></pre>
<script type="module">
  import { run } from "./ymxs/ymxs.js";

  document.getElementById("tune").onchange = async (event) => {
    const json = await event.target.files[0].arrayBuffer();
    const { exitCode, output, report } = await run("ymxs-json-to-csv", [], json);
    document.getElementById("report").textContent = report;
    if (exitCode === 0) {
      const csv = new TextDecoder().decode(output);
      console.log(csv);
    }
  };
</script>
```

The tools run in a Web Worker, so the page responds during a run.

## Under Node

Install the directory as the package `ymxs`.

```bash
npm install ./dist/wasm
```

```js
import { readFile } from "node:fs/promises";
import { run } from "ymxs";

const dump = await readFile("tune.ym");
const { exitCode, output, report } = await run("ym-to-ymxs", ["-r"], dump);
```

For a command line, run the script in the directory.

```bash
node dist/wasm/ymxs-node.mjs ymxs-check < doc/tunes/example.json
```

## Results

`exitCode` is 0 for an output, 1 for an error in the input and 2 for a
wrong call. `output` is the bytes the tool writes and `report` the text
of its warnings, errors and progress. Pass `-silent` for warnings and
errors alone, and `-help` for the flags of a tool.

The options `onReport` and `signal` are in the [command guide][library].

[library]: https://github.com/odipar/YMXS/blob/main/doc/tools.md#13-webassembly
