package io.github.march7.bitwigmcp.common.data;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

public record TranscriptionRequest(String project, String source, String destination,
        int firstBar, int lastBar, String instrument, String clipName) {
    public static final String OPERATION = "arrangement_transcribe_to_midi";

    public TranscriptionRequest {
        if (project.isBlank() || source.isBlank() || destination.isBlank() || source.equals(destination))
            throw invalid("Specify the current project and two different, exact arranger track names");
        if (firstBar < 1 || lastBar < firstBar) throw invalid("Use 1-based inclusive bars in ascending order");
        if (!instrument.matches("[a-z][a-z_0-9]{0,63}")) throw invalid("Invalid NeuralNote instrument");
        if (clipName.isBlank() || clipName.length() > 64 || clipName.matches(".*[/\\\\:].*")
                || clipName.chars().anyMatch(Character::isISOControl))
            throw invalid("Use a short clip name without path separators or control characters");
    }

    public static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
