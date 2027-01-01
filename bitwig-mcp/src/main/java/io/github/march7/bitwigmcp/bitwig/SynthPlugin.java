package io.github.march7.bitwigmcp.bitwig;

/** Bitwig appends a version to the format-specific ID in the document. */
enum SynthPlugin {
    PHAZ6(Phaz6Model.PLUGIN_ID, "audio.phaz6.synth"),
    DENS8(BitwigDens8.PLUGIN_ID, "audio.phaz6.dens8");

    final String vst3;
    final String clapId;

    SynthPlugin(String vst3, String clapId) {
        this.vst3 = vst3;
        this.clapId = clapId;
    }

    String identify(String id) {
        String clap = "clap:" + clapId;
        if (id.equals(clap) || id.startsWith(clap + ":")) return clap;
        int version = id.indexOf(':', "vst3:".length());
        return vst3.equalsIgnoreCase(version < 0 ? id : id.substring(0, version)) ? vst3 : null;
    }
}
