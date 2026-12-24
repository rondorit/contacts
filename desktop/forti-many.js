// Several Fortis read by one agent PC (1.9.11): a device that answers nothing is asked about, by MAC, at every Forti this
// PC has a saved user for - not only the last one read. Pure decisions, tested in test-ts.js.

/** The Fortis this PC keeps a password for: the keys of forti.json are "host|user". */
function known(store) {
  return Object.keys(store || {}).map(k => { const i = k.lastIndexOf("|"); return i > 0 ? { host: k.slice(0, i), user: k.slice(i + 1) } : null; }).filter(Boolean);
}

/**
 * One answer from the answers of all the Fortis about a MAC. Each is: undefined - that Forti did not answer;
 * null - it answered and does not know the MAC; { ip, live } - it knows it.
 * Connected at any of them = connected. Known but not connected: its address, live false. Unknown to all that answered:
 * null. None answered: undefined (says nothing about the device).
 */
function merge(answers) {
  let any = false, hit = null;
  for (const a of answers || []) {
    if (a === undefined) continue;
    any = true;
    if (!a) continue;
    if (a.live) return { ip: a.ip || (hit && hit.ip) || "", live: true };
    if (!hit || (!hit.ip && a.ip)) hit = { ip: a.ip || "", live: false };
  }
  return any ? hit : undefined;
}

module.exports = { known, merge };
