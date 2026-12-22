# YMXS tools in a web page or Node

With `ymxs.js` a web page or a Node program can run the five
[YMXS tools][tools], from one WebAssembly module. A
[release](https://github.com/odipar/YMXS/releases) has it as the package
`wasm`. To build it, run this from the root of the repository.

```bash
TARGETS=wasm release/publish.sh
```

The library is then in `dist/wasm`, and as a zip in `dist/release`.

[tools]: https://github.com/odipar/YMXS/blob/main/doc/tools.md#2-the-five-tools

## In a page

Copy the directory to `ymxs/` beside the page, and serve both over HTTP.
This page converts a tune that the visitor selects to CSV.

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

The tools run in a Web Worker, so the page still responds during a run.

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

To use a tool as a command, run the script in the directory.

```bash
node dist/wasm/ymxs-node.mjs ymxs-check < doc/tunes/example.json
```

## Results

| Field | Value |
|---|---|
| `exitCode` | 0 for an output, 1 for an error in the input, 2 for a wrong call |
| `output` | The bytes that the tool writes |
| `report` | The text of its warnings, errors and progress |

Pass `-silent` for warnings and errors alone, and `-help` for the flags of
a tool. The [command guide][library] describes two options of `run`:
`onReport` and `signal`.

[library]: https://github.com/odipar/YMXS/blob/main/doc/tools.md#13-webassembly
