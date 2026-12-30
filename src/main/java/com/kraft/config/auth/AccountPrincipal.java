package com.kraft.config.auth;

import com.kraft.domain.user.Role;
import com.kraft.domain.user.User;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/** 세션에 보관하는 인증 주체. 로그인 후 비밀번호 해시는 지워진다. */
public class AccountPrincipal implements UserDetails, CredentialsContainer {

    private final Long id;
    private final String email;
    private final String nickname;
    private final List<GrantedAuthority> authorities;
    private String passwordHash;

    public AccountPrincipal(User user) {
        this.id = user.getId();
        this.email = user.getEmail();
        this.nickname = user.getUsername();
        this.passwordHash = user.getPasswordHash();
        this.authorities = List.of(new SimpleGrantedAuthority(user.getRole().getKey()));
    }

    public Long getId() {
        return id;
    }

    public boolean isAdmin() {
        return authorities.stream().anyMatch(a -> Role.ADMIN.getKey().equals(a.getAuthority()));
    }

    public String getNickname() {
        return nickname;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AccountPrincipal principal && id.equals(principal.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "AccountPrincipal[id=" + id + "]";
    }
}
