package com.geezee.api.addresses.web;

import com.geezee.api.addresses.service.CustomerAddressService;
import com.geezee.api.addresses.web.AddressRequests.Create;
import com.geezee.api.addresses.web.AddressRequests.Patch;
import com.geezee.api.addresses.web.AddressResponses.Address;
import com.geezee.api.addresses.web.AddressResponses.ListPage;
import com.geezee.api.auth.domain.SessionUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/addresses")
class AddressesController {
    private final CustomerAddressService addresses;
    AddressesController(CustomerAddressService addresses) { this.addresses = addresses; }

    @GetMapping
    ListPage list(@AuthenticationPrincipal SessionUser user) { return addresses.list(user.id()); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Address create(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody Create body) {
        return addresses.create(user.id(), body);
    }

    @PatchMapping("/{id}")
    Address update(@AuthenticationPrincipal SessionUser user, @PathVariable String id, @Valid @RequestBody Patch body) {
        return addresses.update(user.id(), id, body);
    }

    @PostMapping("/{id}/default")
    Address setDefault(@AuthenticationPrincipal SessionUser user, @PathVariable String id) {
        return addresses.setDefault(user.id(), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal SessionUser user, @PathVariable String id) {
        addresses.delete(user.id(), id);
    }
}
