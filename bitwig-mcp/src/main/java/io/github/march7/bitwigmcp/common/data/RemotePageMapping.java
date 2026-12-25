package io.github.march7.bitwigmcp.common.data;

import java.util.UUID;

public record RemotePageMapping(int slot, String label, String parameter, UUID targetDeviceUuid) {}
