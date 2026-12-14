package com.geezee.api.waitlist.web;

import com.geezee.api.waitlist.service.WaitlistService;
import com.geezee.api.waitlist.web.WaitlistResponses.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
class WaitlistController {
    private final WaitlistService waitlist;
    WaitlistController(WaitlistService waitlist) { this.waitlist = waitlist; }

    @PostMapping("/products/{slug}/waitlist")
    ResponseEntity<Joined> join(@PathVariable String slug, @Valid @RequestBody JoinWaitlistRequest body) {
        var result = waitlist.join(slug, body);
        return ResponseEntity.status(result.alreadyJoined() ? HttpStatus.OK : HttpStatus.CREATED).body(result);
    }

    @GetMapping("/admin/products/{id}/waitlist")
    List<Entry> list(@PathVariable String id) { return waitlist.list(id); }

    @GetMapping("/admin/products/{id}/waitlist/export.csv")
    ResponseEntity<String> csv(@PathVariable String id) {
        return ResponseEntity.ok().header("Content-Type","text/csv; charset=utf-8")
                .header("Content-Disposition","attachment; filename=\"waitlist.csv\"").body(waitlist.csv(id));
    }

    @PostMapping("/admin/products/{id}/waitlist/notify")
    @ResponseStatus(HttpStatus.CREATED)
    NotifyResult notify(@PathVariable String id) { return waitlist.notify(id); }
}
