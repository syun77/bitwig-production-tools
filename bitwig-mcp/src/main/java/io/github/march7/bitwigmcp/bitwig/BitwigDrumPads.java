package io.github.march7.bitwigmcp.bitwig;

import com.bitwig.extension.controller.api.DeviceBank;
import com.bitwig.extension.controller.api.DrumPad;
import com.bitwig.extension.controller.api.DrumPadBank;
import com.bitwig.extension.controller.api.PinnableCursorDevice;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest;
import io.github.march7.bitwigmcp.common.data.DrumMachineRequest.*;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.github.march7.bitwigmcp.common.data.DrumMachineRequest.OPERATION;

final class BitwigDrumPads {
    static final UUID DEVICE_ID = UUID.fromString("8ea97e45-0255-40fd-bc7e-94419741e9d1");
    private static final int MIDI_NOTES = 128;

    private final DrumPadBank bank;
    private final List<DeviceBank> padDevices = new ArrayList<>(MIDI_NOTES);

    BitwigDrumPads(PinnableCursorDevice cursor) {
        cursor.hasDrumPads().markInterested();
        bank = cursor.createDrumPadBank(MIDI_NOTES);
        bank.scrollPosition().markInterested();
        bank.setIndication(false);
        for (int index = 0; index < MIDI_NOTES; index++) {
            DrumPad pad = bank.getItemAt(index);
            pad.name().markInterested();
            pad.volume().exists().markInterested();
            pad.volume().value().markInterested();
            pad.pan().value().markInterested();
            pad.mute().markInterested();
            pad.solo().markInterested();
            pad.isActivated().markInterested();
            DeviceBank devices = pad.createDeviceBank(1);
            devices.itemCount().markInterested();
            devices.getItemAt(0).exists().markInterested();
            devices.getItemAt(0).name().markInterested();
            padDevices.add(devices);
        }
    }

    void alignToNoteZero() {
        if (bank.scrollPosition().get() != 0) bank.scrollPosition().set(0);
    }

    private void requireAlignedBank() {
        if (bank.scrollPosition().get() != 0) {
            throw invalid("Drum pad bank is not aligned to MIDI note zero");
        }
    }

    Map<String, Object> execute(DrumMachineRequest request) {
        requireAlignedBank();
        if (request.action() instanceof ListPads list) {
            List<Map<String, Object>> pads = new ArrayList<>();
            if (list.note() != null) {
                pads.add(snapshot(list.note()));
            } else {
                for (int note = 0; note < MIDI_NOTES; note++) {
                    if (hasChain(note)) pads.add(snapshot(note));
                }
            }
            return Map.of("track_index", request.trackIndex(), "device_index", request.deviceIndex(), "pads", pads);
        }

        int note = switch (request.action()) {
            case LoadSample load -> load.note();
            case InsertDevice insert -> insert.note();
            case SetPad set -> set.note();
            default -> throw invalid("Unsupported drum pad action");
        };
        DrumPad pad = bank.getItemAt(note);
        switch (request.action()) {
            case LoadSample load -> {
                requireEmpty(note);
                if (load.dryRun()) return Map.of("track_index", request.trackIndex(), "device_index",
                    request.deviceIndex(), "note", note, "occupied", false, "requested", false);
                pad.insertionPoint().insertFile(load.path());
            }
            case InsertDevice insert -> {
                requireEmpty(note);
                pad.insertionPoint().insertBitwigDevice(insert.id());
            }
            case SetPad set -> {
                requireChain(note);
                switch (set.control()) {
                    case "name" -> pad.name().set((String) set.value());
                    case "mute" -> pad.mute().set((Boolean) set.value());
                    case "solo" -> pad.solo().set((Boolean) set.value());
                    case "active" -> pad.isActivated().set((Boolean) set.value());
                    case "volume" -> pad.volume().setImmediately((Double) set.value());
                    case "pan" -> pad.pan().setImmediately((Double) set.value());
                    default -> throw invalid("Unsupported pad control");
                }
            }
            default -> throw invalid("Unsupported drum pad action");
        }
        return Map.of("track_index", request.trackIndex(), "device_index", request.deviceIndex(),
            "note", note, "requested", true);
    }

    private Map<String, Object> snapshot(int note) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("note", note);
        boolean occupied = hasChain(note);
        result.put("occupied", occupied);
        if (occupied) {
            DrumPad pad = bank.getItemAt(note);
            DeviceBank devices = padDevices.get(note);
            int count = devices.getItemAt(0).exists().get() ? devices.itemCount().get() : 0;
            result.put("name", pad.name().get());
            result.put("device_count", count);
            if (count > 0) result.put("first_device", devices.getItemAt(0).name().get());
            result.put("mute", pad.mute().get());
            result.put("solo", pad.solo().get());
            result.put("active", pad.isActivated().get());
            result.put("volume", pad.volume().value().get());
            result.put("pan", pad.pan().value().get());
        }
        return result;
    }

    private boolean hasChain(int note) {
        return bank.getItemAt(note).volume().exists().get();
    }

    private void requireEmpty(int note) {
        if (hasChain(note)) throw invalid("The destination drum pad is occupied");
    }

    private void requireChain(int note) {
        if (!hasChain(note)) throw invalid("The drum pad has no chain");
    }

    static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
