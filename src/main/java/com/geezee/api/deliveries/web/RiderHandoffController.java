package com.geezee.api.deliveries.web;

import com.geezee.api.deliveries.service.RiderHandoffService;
import com.geezee.api.deliveries.web.DeliveryResponses.RiderConfirm;
import com.geezee.api.deliveries.web.DeliveryResponses.RiderHandoff;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/rider/handoff")
class RiderHandoffController {
    private final RiderHandoffService handoff;

    RiderHandoffController(RiderHandoffService handoff) {
        this.handoff = handoff;
    }

    @GetMapping("/{token}")
    RiderHandoff view(@PathVariable String token) {
        return handoff.view(token);
    }

    @PostMapping("/{token}/confirm")
    RiderConfirm confirm(@PathVariable String token, @Valid @RequestBody RiderConfirmRequest body) {
        return handoff.confirm(token, body.code());
    }

    record RiderConfirmRequest(
            @Text @NotNull @Pattern(regexp = "\\d{4}") String code) {}
}