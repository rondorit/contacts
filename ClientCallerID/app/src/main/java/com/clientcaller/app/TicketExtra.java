package com.clientcaller.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** A ticket's more handlers (outsourcing providers, each with its own status there) and its WhatsApp group,
 *  kept as JSON in the ticket ("extra"). Pure Java + org.json (unit-tested). */
final class TicketExtra {
    static final class Prov {
        String name = "", phone = "", status = "";
        Prov() {}
        Prov(String name, String phone) { this.name = name == null ? "" : name.trim(); this.phone = phone == null ? "" : phone.trim(); }
    }

    final List<Prov> provs = new ArrayList<>();
    /** The ticket's WhatsApp group: its name, its id ("...@g.us", may be empty) and the WhatsApp app it is in. */
    String groupName = "", groupJid = "", groupPkg = "";

    static TicketExtra parse(String s) {
        TicketExtra x = new TicketExtra();
        if (s == null || s.trim().isEmpty()) return x;
        try {
            JSONObject o = new JSONObject(s);
            JSONArray a = o.optJSONArray("provs");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject p = a.optJSONObject(i);
                if (p == null || p.optString("name").trim().isEmpty()) continue;
                Prov v = new Prov(p.optString("name"), p.optString("phone"));
                v.status = p.optString("status");
                x.provs.add(v);
            }
            JSONObject g = o.optJSONObject("group");
            if (g != null) { x.groupName = g.optString("name"); x.groupJid = g.optString("jid"); x.groupPkg = g.optString("pkg"); }
        } catch (Exception e) {
            // a broken value from an old version / another device: start empty (nothing to log in a pure class)
        }
        return x;
    }

    String toJson() {
        try {
            JSONObject o = new JSONObject();
            if (!provs.isEmpty()) {
                JSONArray a = new JSONArray();
                for (Prov p : provs) a.put(new JSONObject().put("name", p.name).put("phone", p.phone).put("status", p.status));
                o.put("provs", a);
            }
            if (!groupName.isEmpty() || !groupJid.isEmpty())
                o.put("group", new JSONObject().put("name", groupName).put("jid", groupJid).put("pkg", groupPkg));
            return o.length() == 0 ? "" : o.toString();
        } catch (Exception e) {
            return "";
        }
    }

    Prov find(String name) {
        if (name == null) return null;
        for (Prov p : provs) if (p.name.equalsIgnoreCase(name.trim())) return p;
        return null;
    }

    /** Adds a handler; false when it is empty, the main provider, or already in the list. */
    boolean add(String name, String phone, String mainProvider) {
        if (name == null || name.trim().isEmpty()) return false;
        if (mainProvider != null && name.trim().equalsIgnoreCase(mainProvider.trim())) return false;
        if (find(name) != null) return false;
        provs.add(new Prov(name, phone));
        return true;
    }

    boolean remove(String name) {
        Prov p = find(name);
        return p != null && provs.remove(p);
    }

    boolean hasGroup() { return !groupName.isEmpty() || !groupJid.isEmpty(); }
}
