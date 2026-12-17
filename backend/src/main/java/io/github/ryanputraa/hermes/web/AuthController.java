package io.github.ryanputraa.hermes.web;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets the UI check a token before saving it. The filter has already done the real work. */
@RestController
public class AuthController {

    @GetMapping("/api/auth")
    public Map<String, Boolean> check() {
        return Map.of("ok", true);
    }
}
