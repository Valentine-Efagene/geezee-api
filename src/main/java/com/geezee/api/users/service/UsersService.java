package com.geezee.api.users.service;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.users.domain.User;
import com.geezee.api.users.domain.UserRole;
import com.geezee.api.users.repository.UserRepository;
import com.geezee.api.users.web.UserProfile;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class UsersService {
    private final UserRepository users;
    private final GeezeeProperties config;

    public UsersService(UserRepository users, GeezeeProperties config) {
        this.users = users;
        this.config = config;
    }

    public User findById(String id) { return users.findById(id); }
    public User findByEmail(String email) { return users.findByEmail(email.trim().toLowerCase(Locale.ROOT)); }

    public User create(String email, String name, String phone, String hash, boolean verified) {
        var role = isAdminEmail(email) ? UserRole.ADMIN : UserRole.USER;
        return users.insert(UUID.randomUUID().toString(), email, name, phone, hash, role, verified);
    }

    public User updateProfile(String id, String name, String phone) {
        return users.updateProfile(id, name, phone);
    }

    public boolean isAdminEmail(String email) {
        return Arrays.stream(config.auth().adminEmails().split(",")).map(String::trim).anyMatch(email::equalsIgnoreCase);
    }

    public static UserProfile profile(User user) {
        return new UserProfile(user.id(), user.email(), user.name(), user.phone(), user.role());
    }

    public static SessionUser session(User user, boolean secondFactor) {
        return new SessionUser(user.id(), user.email(), user.name(), user.phone(), user.role(), user.createdAt(), secondFactor);
    }
}
