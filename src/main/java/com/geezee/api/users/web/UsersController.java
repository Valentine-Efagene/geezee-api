package com.geezee.api.users.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.web.ApiTime;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class UsersController {
    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal SessionUser session) {
        return new MeResponse(session.id(), session.email(), session.name(), session.role(), ApiTime.iso(session.createdAt()));
    }
}
