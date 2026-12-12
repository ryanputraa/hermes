package io.github.ryanputraa.kurir.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Sends the Vue app's routes to index.html so a reload on an inbox page works. */
@Controller
public class SpaController {

    @GetMapping({"/i/{id}", "/i/{id}/**"})
    public String app() {
        return "forward:/index.html";
    }
}
