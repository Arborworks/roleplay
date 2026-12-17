"""Arbor's scripted client (join_bot.py) with two more console cues, for tests with two players at once.

  arbor-cue say <text>        sends a normal chat message (what a player types without a slash)
  arbor-cue click <player>    right-clicks that player, if the server has shown them to this client

Usage: ARBOR_REPO=<arbor checkout> python3 -I rp_bot.py <port> <name> <seconds> --events
Everything else is join_bot.py's own behaviour. Offline-mode, loopback test servers only.
"""
import importlib.util, os, sys

spec = importlib.util.spec_from_file_location("join_bot", os.path.join(os.environ["ARBOR_REPO"], "scripts", "join_bot.py"))
jb = importlib.util.module_from_spec(spec)
sys.modules["join_bot"] = jb
spec.loader.exec_module(jb)

seen = {}   # entity UUID (16 bytes) -> entity id, from every add_entity packet
plain_recv, plain_cue = jb.Conn.recv, jb.run_cue


def recv(self):
    pid, data = plain_recv(self)
    if pid == jb.CB_ADD_ENTITY:   # entity id varint, UUID, ...; the same number means something else before the play state
        try:
            eid, p = jb._varint_at(data, 0)
            if len(data) >= p + 16:
                seen[data[p:p + 16]] = eid
        except IndexError:
            pass
    return pid, data


def run_cue(c, cue, entities, args=(), pos=None):
    if cue == "say":
        text = " ".join(args).strip("\"'")
        jb.chat(c, text)
        print("bot: said %s" % text, flush=True)
    elif cue == "click":
        who = args[0].strip("\"'")
        eid = seen.get(jb.offline_uuid(who))
        if eid is None:
            print("bot: cannot see %s" % who, flush=True)
            return
        plain_cue(c, "interact", [eid], (), pos)
    else:
        plain_cue(c, cue, entities, args, pos)


jb.Conn.recv, jb.run_cue = recv, run_cue
jb.main()
