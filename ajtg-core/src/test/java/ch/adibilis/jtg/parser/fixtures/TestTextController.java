package ch.adibilis.jtg.parser.fixtures;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/text")
public class TestTextController {

    @GetMapping("/plain")
    public String plain() { return null; }

    @GetMapping("/entity")
    public ResponseEntity<String> entity() { return null; }

    @GetMapping("/mono")
    public Mono<String> mono() { return null; }

    @GetMapping("/list")
    public List<String> list() { return null; }

    @GetMapping("/uuid")
    public UUID uuid() { return null; }
}
