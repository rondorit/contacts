// Customers' API secrets (the Morning invoicing key) are kept encrypted in the database: AES-256-GCM with a key that lives
// outside it (ACCT_SECRET_KEY - a GitHub secret written to functions/.env at deploy). Without that key set, values are kept
// as they were (plain) - nothing breaks; once it is set, a plain value is sealed the next time it is read.
// A sealed value: "enc:v1:<iv>:<tag>:<data>" (base64).
const crypto = require("crypto");
const PREFIX = "enc:v1:";
const keyOf = (k) => (k ? crypto.createHash("sha256").update(String(k)).digest() : null);
const isSealed = (v) => typeof v === "string" && v.startsWith(PREFIX);

function seal(text, secretKey) {
  const key = keyOf(secretKey);
  if (!key || isSealed(text) || typeof text !== "string" || !text) return text;
  const iv = crypto.randomBytes(12), c = crypto.createCipheriv("aes-256-gcm", key, iv);
  const data = Buffer.concat([c.update(text, "utf8"), c.final()]);
  return PREFIX + [iv, c.getAuthTag(), data].map((b) => b.toString("base64")).join(":");
}

function open(value, secretKey) {
  if (!isSealed(value)) return value;
  const key = keyOf(secretKey);
  if (!key) throw new Error("secret_key_missing");   // sealed, but the server lost its key: the customer connects again
  const [iv, tag, data] = value.slice(PREFIX.length).split(":").map((x) => Buffer.from(x || "", "base64"));
  try {
    const d = crypto.createDecipheriv("aes-256-gcm", key, iv);
    d.setAuthTag(tag);
    return Buffer.concat([d.update(data), d.final()]).toString("utf8");
  } catch (e) { throw new Error("secret_key_wrong"); }
}

module.exports = { seal, open, isSealed };
