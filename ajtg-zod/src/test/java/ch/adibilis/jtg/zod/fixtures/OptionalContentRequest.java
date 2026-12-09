package ch.adibilis.jtg.zod.fixtures;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Optional;

/** Constraints on an Optional's content, written where Bean Validation reads them. */
public class OptionalContentRequest {
    private Optional<@Size(min = 1, max = 5) String> nick;

    private Optional<@NotBlank String> title;
}
