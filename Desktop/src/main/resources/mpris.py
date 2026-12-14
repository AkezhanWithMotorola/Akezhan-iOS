import hashlib
import json
import sys
import threading

import dbus
import dbus.service
from dbus.mainloop.glib import DBusGMainLoop
from gi.repository import GLib

ROOT = "org.mpris.MediaPlayer2"
PLAYER = f"{ROOT}.Player"
PROPS = "org.freedesktop.DBus.Properties"
PATH = "/org/mpris/MediaPlayer2"
NO_TRACK = f"{PATH}/TrackList/NoTrack"


class MediaSession(dbus.service.Object):
    def __init__(self, name):
        super().__init__(name, PATH)
        self.state = {}
        self.player = self.player_properties()

    def root_properties(self):
        return dict(
            Identity="LorMusic", DesktopEntry="com.lormusic.desktop",
            CanQuit=False, CanRaise=False, HasTrackList=False,
            SupportedUriSchemes=dbus.Array([], signature="s"),
            SupportedMimeTypes=dbus.Array([], signature="s"),
        )

    def player_properties(self):
        state = self.state
        has_track = bool(state.get("id"))
        track_id = hashlib.sha256(state.get("id", "").encode()).hexdigest()
        metadata = {"mpris:trackid": dbus.ObjectPath(f"{PATH}/track/{track_id}" if has_track else NO_TRACK)}
        if has_track:
            metadata.update({
                "xesam:title": state["title"],
                "xesam:artist": dbus.Array([state["artist"]], signature="s"),
                "xesam:album": state["album"],
                "mpris:length": dbus.Int64(max(0, state["duration"]) * 1000),
            })
            if state["art"].startswith(("https://", "http://", "file://")):
                metadata["mpris:artUrl"] = state["art"]
        return dict(
            PlaybackStatus="Playing" if state.get("playing") else "Paused" if has_track else "Stopped",
            Metadata=dbus.Dictionary(metadata, signature="sv"),
            Position=dbus.Int64(max(0, state.get("position", 0)) * 1000),
            Rate=1.0, MinimumRate=1.0, MaximumRate=1.0, Volume=1.0,
            Shuffle=False, LoopStatus="None", CanControl=True,
            CanGoNext=state.get("queueSize", 0) > 1, CanGoPrevious=state.get("queueSize", 0) > 1,
            CanPlay=has_track, CanPause=has_track, CanSeek=has_track and state.get("duration", 0) > 0,
        )

    @dbus.service.method(PROPS, in_signature="s", out_signature="a{sv}")
    def GetAll(self, interface):
        if interface == ROOT:
            return self.root_properties()
        if interface == PLAYER:
            return self.player
        raise dbus.exceptions.DBusException("Unknown interface", name="org.freedesktop.DBus.Error.UnknownInterface")

    @dbus.service.method(PROPS, in_signature="ss", out_signature="v")
    def Get(self, interface, name):
        values = self.GetAll(interface)
        if name not in values:
            raise dbus.exceptions.DBusException("Unknown property", name="org.freedesktop.DBus.Error.UnknownProperty")
        return values[name]

    @dbus.service.method(PROPS, in_signature="ssv")
    def Set(self, interface, name, value):
        raise dbus.exceptions.DBusException("Read-only property", name="org.freedesktop.DBus.Error.PropertyReadOnly")

    @dbus.service.signal(PROPS, signature="sa{sv}as")
    def PropertiesChanged(self, interface, changed, invalidated):
        pass

    def update(self, state):
        self.state = state
        previous, self.player = self.player, self.player_properties()
        changed = {key: value for key, value in self.player.items()
                   if key != "Position" and previous.get(key) != value}
        if changed:
            self.PropertiesChanged(PLAYER, changed, [])

    @dbus.service.method(PLAYER)
    def PlayPause(self):
        print("PlayPause", flush=True)

    @dbus.service.method(PLAYER)
    def Play(self):
        print("Play", flush=True)

    @dbus.service.method(PLAYER)
    def Pause(self):
        print("Pause", flush=True)

    @dbus.service.method(PLAYER)
    def Next(self):
        print("Next", flush=True)

    @dbus.service.method(PLAYER)
    def Previous(self):
        print("Previous", flush=True)

    @dbus.service.method(PLAYER)
    def Stop(self):
        print("Pause", flush=True)
        print("seek:0", flush=True)

    @dbus.service.method(PLAYER, in_signature="x")
    def Seek(self, offset):
        self.seek_to(self.state.get("position", 0) + int(offset) // 1000)

    @dbus.service.method(PLAYER, in_signature="ox")
    def SetPosition(self, track_id, position):
        if track_id == self.player["Metadata"]["mpris:trackid"]:
            self.seek_to(int(position) // 1000)

    def seek_to(self, position):
        duration = self.state.get("duration", 0)
        if duration > 0:
            print(f"seek:{max(0, min(position, duration))}", flush=True)


def main():
    DBusGMainLoop(set_as_default=True)
    bus = dbus.SessionBus()
    name = dbus.service.BusName(f"{ROOT}.LorMusic", bus=bus, do_not_queue=True)
    session = MediaSession(name)
    loop = GLib.MainLoop()

    def read_states():
        for line in sys.stdin:
            GLib.idle_add(session.update, json.loads(line))
        GLib.idle_add(loop.quit)

    threading.Thread(target=read_states, daemon=True).start()
    loop.run()


if __name__ == "__main__":
    main()
