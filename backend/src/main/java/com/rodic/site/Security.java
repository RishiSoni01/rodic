package com.rodic.site;

import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class Security {
  @Bean
  PasswordEncoder encoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  UserDetailsService users(JdbcTemplate db) {
    return id -> {
      var rows = db.queryForList("SELECT * FROM app_user WHERE id=?", id);
      if (rows.isEmpty()) throw new UsernameNotFoundException(id);
      var u = rows.getFirst();
      return User.withUsername(id)
          .password((String) u.get("password"))
          .roles((String) u.get("role"))
          .build();
    };
  }

  @Bean
  SecurityFilterChain filter(HttpSecurity h) throws Exception {
    return h.addFilterBefore(
            new ClientHeaderFilter(),
            org.springframework.security.web.authentication.www.BasicAuthenticationFilter.class)
        .csrf(c -> c.ignoringRequestMatchers("/api/**"))
        .sessionManagement(
            s ->
                s.sessionCreationPolicy(
                    org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            a -> a.requestMatchers("/health").permitAll().anyRequest().authenticated())
        .httpBasic(b -> {})
        .build();
  }
}
