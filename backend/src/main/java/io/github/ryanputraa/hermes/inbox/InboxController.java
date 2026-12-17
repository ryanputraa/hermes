package io.github.ryanputraa.hermes.inbox;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/inboxes")
public class InboxController {

    private final InboxService service;

    public InboxController(InboxService service) {
        this.service = service;
    }

    @GetMapping
    public List<InboxView> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InboxView create(@Valid @RequestBody InboxRequest body) {
        return service.create(body);
    }

    @GetMapping("/{id}")
    public InboxView get(@PathVariable long id) {
        return service.view(id);
    }

    @PutMapping("/{id}")
    public InboxView update(@PathVariable long id, @Valid @RequestBody InboxRequest body) {
        return service.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        service.delete(id);
    }

    /** Deletes every captured request in the inbox and keeps its settings. */
    @DeleteMapping("/{id}/requests")
    public Map<String, Long> clear(@PathVariable long id) {
        return Map.of("deleted", service.clear(id));
    }
}
