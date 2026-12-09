package ch.adibilis.jtg.zod.fixtures;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/** Bean Validation size constraints on maps, next to a list and a string for contrast. */
public class MapSizeRequest {
    @Size(min = 1, max = 10)
    private Map<String, String> labels;

    @Size(max = 10)
    private @Nullable Map<String, String> fields;

    @NotEmpty
    private Map<String, Integer> counts;

    @Size(min = 1, max = 10)
    private List<String> tags;

    @Size(max = 20)
    private @Nullable String note;
}
