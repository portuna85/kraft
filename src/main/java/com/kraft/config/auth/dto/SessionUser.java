package com.kraft.config.auth.dto;

import com.kraft.domain.user.User;
import lombok.Getter;

import java.io.Serializable;

@Getter
public class SessionUser implements Serializable {

    private User username;
    private User email;

    public SessionUser(User user) {

    }
}

