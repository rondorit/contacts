// onit:// links: what Windows passes on the command line becomes a command for the screens (or nothing).
const assert = require("assert");
const { linkOf } = require("./app-link");

assert.deepStrictEqual(linkOf(["C:\\app\\On IT.exe", "onit://mon?q=AA:BB:CC:DD:EE:FF"]), { cmd: "mon", arg: "AA:BB:CC:DD:EE:FF" });
assert.deepStrictEqual(linkOf(["x.exe", "--flag", "onit://mon/?q=aabbccddeeff"]), { cmd: "mon", arg: "aabbccddeeff" });   // Windows may add the slash
assert.deepStrictEqual(linkOf(["onit://mon?q=175.16.0.1"]), { cmd: "mon", arg: "175.16.0.1" });
assert.deepStrictEqual(linkOf(["onit://mon?q=AA-BB-CC-DD-EE-FF"]), { cmd: "mon", arg: "AA-BB-CC-DD-EE-FF" });
assert.deepStrictEqual(linkOf(["\"onit://mon?q=10.0.0.7\""]), { cmd: "mon", arg: "10.0.0.7" });
assert.deepStrictEqual(linkOf(["onit://mon"]), { cmd: "mon", arg: "" });
assert.deepStrictEqual(linkOf(["ONIT://MON?q=1.2.3.4"]), { cmd: "mon", arg: "1.2.3.4" });
// anything that is not a MAC / an IP is dropped: the monitoring opens with no search
assert.deepStrictEqual(linkOf(["onit://mon?q=<script>alert(1)</script>"]), { cmd: "mon", arg: "" });
assert.deepStrictEqual(linkOf(["onit://mon?q=" + "A".repeat(80)]), { cmd: "mon", arg: "" });
// an unknown command, another protocol, no link
assert.strictEqual(linkOf(["onit://reload"]), null);
assert.strictEqual(linkOf(["onit://ticket?q=AB"]), null);
assert.strictEqual(linkOf(["https://mon?q=1.2.3.4", "--hidden"]), null);
assert.strictEqual(linkOf([]), null);
assert.strictEqual(linkOf(null), null);
console.log("app-link OK");
