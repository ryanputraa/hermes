package io.github.ryanputraa.hermes.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Sends the web app's own routes to index.html, so a reload or a shared link on any page works. Keep the list in
 * step with frontend/src/router.ts.
 */
@Controller
public class SpaController {

    @GetMapping({"/new", "/i/{id:\\d+}", "/i/{id:\\d+}/settings", "/i/{id:\\d+}/{requestId:\\d+}"})
    public String app() {
        return "forward:/index.html";
    }
}
