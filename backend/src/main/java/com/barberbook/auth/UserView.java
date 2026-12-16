package com.barberbook.auth;

import com.barberbook.user.Role;
import com.barberbook.user.UserAccount;

/** What the API shows about a user. Never includes the password hash. */
public record UserView(long id, String email, String name, Role role) {

    public static UserView of(UserAccount user) {
        return new UserView(user.getId(), user.getEmail(), user.getName(), user.getRole());
    }
}
