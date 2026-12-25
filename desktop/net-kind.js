// 🔀 What a scanned address is, from its open ports and what it said about itself (web page title, SSH banner, SNMP).
// Pure logic, tested in test-kind.js. Until 1.9.15 a switch was never recognised: it came out "other", or "router"
// when port 53 / 8291 was open (a MikroTik CRS).

// model names / descriptions of switches (managed and smart): Cisco Catalyst (C2960, C9200..) / SG / CBS / SF, HP ProCurve / Aruba /
// OfficeConnect / JG, D-Link DGS / DES, TP-Link TL-SG / SG / JetStream, Netgear GS / XS / ProSAFE, Ubiquiti USW / EdgeSwitch /
// UniFi Switch, MikroTik CRS / CSS, Juniper EX, Dell PowerConnect / N-series, Planet GS / FGSW, Zyxel GS / XGS, FortiSwitch
const SWITCH_RE = /\bswitch\b|switching|catalyst|procurve|officeconnect|aruba\s*(?:instant\s*on\s*)?(?:\d{4}|1[89]\d0|cx)|jetstream|prosafe|edgeswitch|unifi\s*switch|fortiswitch|powerconnect|\bc(?:29|35|36|37|38|92|93|10)\d{2}\b|\b(?:dgs|des|tl-sg|tl-sl|sg|gs|gsm|xs|xgs|cbs|sf|usw|crs|css|ex|fgsw|jg|jl)-?\d{3,5}/i;

function isSwitchText(s) {
  return SWITCH_RE.test(String(s || ""));
}

/**
 * ports: the open TCP ports; fp: { http: { title, server, realm }, ssh, ftp, model: { maker, model }, snmp: { descr, services } }.
 * SNMP sysServices is a bit mask of the layers it serves: 2 = layer 2 (bridging), 4 = layer 3 (routing).
 */
function guessKind(ports, fp) {
  const has = p => (ports || []).includes(p);
  const f = fp || {};
  const snmp = f.snmp || {};
  const svc = Number(snmp.services) || 0;
  if (isSwitchText(snmp.descr)) return "switch";
  if (svc && (svc & 2) && !(svc & 4)) return "switch";        // bridges, does not route
  const said = [f.http && f.http.title, f.http && f.http.server, f.http && f.http.realm, f.ssh, f.model && f.model.model, f.model && f.model.maker].filter(Boolean).join(" ");
  if (isSwitchText(said)) return "switch";
  if (has(8291)) return "router";
  if (has(9100)) return "printer";
  if (has(37777) || has(554) || has(8000)) return has(445) ? "server" : "camera";
  if (has(5000) || has(5001)) return "server";
  if (has(3389) || has(445)) return "pc";
  if (has(53)) return "router";
  if (svc & 4) return "router";
  return "other";
}

module.exports = { guessKind, isSwitchText };
