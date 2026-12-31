// The bridge between the On IT pages and the Windows app (menu commands, command center, client agent).
const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("onitDesktop", {
  info: () => ipcRenderer.invoke("app-info"),
  // 📦 1.8.3: a setup package - the code from the clipboard (first run) and the PC's settings (start with Windows, background)
  setup: { clip: () => ipcRenderer.invoke("setup-clip"), apply: o => ipcRenderer.invoke("setup-apply", { autostart: o && o.autostart, background: o && o.background }) },
  // ⬆️ 1.8.0: self-update (check now / on-off) and its state
  update: { now: () => ipcRenderer.invoke("upd-now"), set: on => ipcRenderer.invoke("upd-set", !!on), onState: cb => ipcRenderer.on("onit-update", (e, s) => cb(s)) },
  openCommand: () => ipcRenderer.send("open-command"),
  openPlatform: page => ipcRenderer.send("open-platform", String(page || "a.html")),
  openTicket: id => ipcRenderer.send("open-ticket", String(id || "")),
  mainCmd: (cmd, arg) => ipcRenderer.send("main-cmd", { cmd: String(cmd || ""), arg }),
  onCommand: cb => ipcRenderer.on("onit-cmd", (e, c) => cb(c)),
  // 🔗 1.9.27: the onit:// link that started the app (once)
  linkTake: () => ipcRenderer.invoke("link-take"),
  // 🌐 a device's web admin in its own window, logged in from the network table
  admin: { open: o => ipcRenderer.invoke("admin-open", { url: String(o.url || ""), user: String(o.user || ""), pass: String(o.pass || ""), title: String(o.title || ""),
    logins: Array.isArray(o.logins) ? o.logins.slice(0, 6).map(x => ({ u: String((x && x.u) || ""), p: String((x && x.p) || "") })) : [] }) },
  agent: {
    get: () => ipcRenderer.invoke("agent-get"),
    choose: () => ipcRenderer.invoke("agent-choose"),
    preview: (file, table) => ipcRenderer.invoke("agent-preview", String(file || ""), String(table || "")),
    set: cfg => ipcRenderer.invoke("agent-set", { file: String(cfg.file || ""), table: String(cfg.table || ""), on: !!cfg.on }),
    now: () => ipcRenderer.invoke("agent-now"),
    table: (t, file) => ipcRenderer.invoke("agent-table", String(t || ""), String(file || "")),
    tables: file => ipcRenderer.invoke("agent-tables", String(file || "")),
    netChoose: () => ipcRenderer.invoke("agent-net-choose"),
    netSet: file => ipcRenderer.invoke("agent-net-set", String(file || "")),
    onRows: cb => ipcRenderer.on("onit-agent-rows", (e, d) => cb(d)),
    onState: cb => ipcRenderer.on("onit-agent-state", (e, s) => cb(s)),
    state: s => ipcRenderer.send("agent-state", s)
  },
  // 🗺️ the router map: MAC -> apartments / residents sharing that router
  map: {
    multi: true,   // 1.7.8: several map files
    get: () => ipcRenderer.invoke("map-get"),
    choose: () => ipcRenderer.invoke("map-choose"),
    preview: files => ipcRenderer.invoke("map-preview", (Array.isArray(files) ? files : [files]).map(f => String(f || ""))),
    set: cfg => ipcRenderer.invoke("map-set", { files: (cfg && Array.isArray(cfg.files) ? cfg.files : [cfg && cfg.file]).map(f => String(f || "")), on: !!(cfg && cfg.on) }),
    read: () => ipcRenderer.invoke("map-read"),
    onChange: cb => ipcRenderer.on("onit-map-changed", (e, d) => cb(d))
  },
  // 💾 write a table into an Access file (built when missing)
  access: {
    choose: () => ipcRenderer.invoke("access-choose"),
    write: spec => ipcRenderer.invoke("access-write", spec),
    relate: spec => ipcRenderer.invoke("access-relate", spec),
    relateKey: true,   // 1.9.22: relate takes parent.keyCol - a clean-MAC column added to the user's table, the tables related by it   // 1.9.21: a relationship + a query of the matches with the user's own table
    open: file => ipcRenderer.invoke("access-open", String(file || "")),
    agentFile: () => ipcRenderer.invoke("access-agent-file"),
    show: mac => ipcRenderer.invoke("access-show", String(mac || "")),
    related: who => ipcRenderer.invoke("access-related", who || {}),   // 1.9.29: everything the Access file holds about one client
    showRow: row => ipcRenderer.invoke("access-show-row", row || {})   // 1.9.29: open Access on that row's form (a resident's card)   // 1.9.28: open the Access file on the form of that MAC
  },
  // 🩺 1.9.0: router diagnosis (read only: network tests + the status pages of its web admin) and a device's model
  diag: { run: o => ipcRenderer.invoke("diag-run", { host: String(o.host || ""), url: String(o.url || ""),
      logins: Array.isArray(o.logins) ? o.logins.slice(0, 6).map(x => ({ u: String((x && x.u) || ""), p: String((x && x.p) || "") })) : [] }),
    model: host => ipcRenderer.invoke("diag-model", String(host || "")) },
  // 🔬 1.9.16: the deep investigation of one device (read only): ports, SNMP, its web admin, the devices behind it
  inv: { run: o => ipcRenderer.invoke("inv-run", { host: String(o.host || ""), url: String(o.url || ""), mac: String(o.mac || ""), byMac: !!o.byMac, kind: String(o.kind || ""), manual: !!o.manual, okMac: String(o.okMac || ""), hint: String(o.hint || ""), alts: (Array.isArray(o.alts) ? o.alts : []).map(String),
    logins: Array.isArray(o.logins) ? o.logins.slice(0, 6).map(x => ({ u: String((x && x.u) || ""), p: String((x && x.p) || ""), tag: String((x && x.tag) || "") })) : [] }) },
  // 🛰️ the monitoring agent on this PC
  mon: {
    set: list => ipcRenderer.invoke("mon-set", list),
    now: ids => ipcRenderer.invoke("mon-now", ids || null),
    host: () => ipcRenderer.invoke("mon-host"),
    fortis: () => ipcRenderer.invoke("forti-list"),   // 1.9.35: the Fortis this PC keeps a password for (no password is returned)
    fortiDel: (host, user) => ipcRenderer.invoke("forti-del", String(host || ""), String(user || "")),
    fdb: (host, community, pass) => ipcRenderer.invoke("mon-fdb", String(host || ""), String(community || ""), pass ? String(pass) : ""),
    onResults: cb => ipcRenderer.on("onit-mon-results", (e, r) => cb(r)),
    scan: opts => ipcRenderer.invoke("mon-scan", { targets: String((opts && opts.targets) || "") }),
    nets: () => ipcRenderer.invoke("mon-nets"),   // 1.7.9: this PC's networks with their real masks
    onScan: cb => ipcRenderer.on("onit-mon-scan", (e, p) => cb(p))
  }
});
