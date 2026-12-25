package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.CursorTrack;
import com.bitwig.extension.controller.api.DeviceBank;
import com.bitwig.extension.controller.api.InsertionPoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A bank on the selected track itself, independent of the selected device's nested chain. */
final class SelectedPresetTarget {
    private final CursorTrack track;
    private final DeviceBank devices;
    private final InsertionPoint end;

    SelectedPresetTarget(CursorTrack track) {
        this.track = track;
        track.channelId().markInterested();
        end = track.endOfDeviceChainInsertionPoint();
        devices = track.createDeviceBank(128);
        devices.itemCount().markInterested();
        for (int i = 0; i < devices.getSizeOfBank(); i++) {
            var d = devices.getItemAt(i);
            d.exists().markInterested();
            d.name().markInterested();
            d.deviceType().markInterested();
            d.presetName().markInterested();
        }
    }

    BitwigApiFacade.PresetTarget read(String project) {
        String type = track.trackType().get();
        if (!track.exists().get() || track.isGroup().get() || track.position().get() < 0
                || track.channelId().get().isBlank()
                || !("Instrument".equalsIgnoreCase(type) || "Hybrid".equalsIgnoreCase(type)))
            throw new IllegalStateException("インストゥルメントまたはハイブリッドトラックを選択してください。");
        int count = devices.itemCount().get();
        if (count < 0 || count > devices.getSizeOfBank()) throw unreadable();
        var chain = new ArrayList<BitwigApiFacade.PresetSlot>();
        int instrument = -1, firstFx = count;
        for (int i = 0; i < count; i++) {
            var d = devices.getItemAt(i);
            if (!d.exists().get()) throw unreadable();
            String kind = d.deviceType().get().toLowerCase(Locale.ROOT);
            if (kind.contains("instrument")) {
                if (instrument >= 0) throw new IllegalStateException("音源が複数あるため対象を特定できません。");
                instrument = i;
            } else if (!kind.contains("note") && !kind.contains("midi")) {
                if (!kind.contains("audio") && !kind.contains("fx") && !kind.contains("effect")) throw unreadable();
                firstFx = Math.min(i, firstFx);
            }
            chain.add(new BitwigApiFacade.PresetSlot(d.name().get(), kind, d.presetName().get()));
        }
        return new BitwigApiFacade.PresetTarget(project, track.channelId().get(), track.position().get(),
            track.name().get(), type, List.copyOf(chain), instrument >= 0 ? instrument : firstFx, instrument >= 0);
    }

    private static IllegalStateException unreadable() {
        return new IllegalStateException("デバイス構成を確認できません。読み込み完了後に選択し直してください。");
    }

    void load(BitwigApiFacade.PresetTarget expected, String path) {
        if (!expected.equals(read(expected.project())))
            throw new IllegalStateException("選択トラックまたはデバイスが変わりました。一覧から選び直してください。");
        int index = expected.index();
        InsertionPoint point = index == expected.chain().size() ? end
            : expected.replace() ? devices.getItemAt(index).replaceDeviceInsertionPoint()
            : devices.getItemAt(index).beforeDeviceInsertionPoint();
        point.insertFile(path);
    }
}
