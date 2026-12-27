package com.kraft.domain.user;

import com.kraft.domain.BaseEntity;
import com.kraft.domain.post.Post;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.NoArgsConstructor;


/**
 * 로그인 방식은 이메일 패스워드 방식이다.
 */
@Getter
@NoArgsConstructor
@Entity
public class User extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 유저 닉네임
    private String username;

    private String password;

    private String email;

    private Post post;
}
