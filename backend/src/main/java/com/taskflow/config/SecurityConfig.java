package com.taskflow.config;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.*;
import java.util.List;
@Configuration public class SecurityConfig {
 @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder();}
 @Bean UserDetailsService noFormUsers(){return username->{throw new UsernameNotFoundException("Use the application session authentication endpoint");};}
 @Bean SecurityFilterChain filterChain(HttpSecurity http) throws Exception { var repo=CookieCsrfTokenRepository.withHttpOnlyFalse();repo.setCookiePath("/");return http.csrf(c->c.csrfTokenRepository(repo).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())).cors(c->{}).authorizeHttpRequests(a->a.anyRequest().permitAll()).build(); }
 @Bean CorsConfigurationSource corsConfigurationSource(){var c=new CorsConfiguration(); c.setAllowedOrigins(List.of(System.getenv().getOrDefault("FRONTEND_ORIGIN","http://localhost:5173"))); c.setAllowedMethods(List.of("GET","POST","PATCH","DELETE","OPTIONS")); c.setAllowedHeaders(List.of("Content-Type","X-XSRF-TOKEN")); c.setAllowCredentials(true); var s=new UrlBasedCorsConfigurationSource();s.registerCorsConfiguration("/**",c);return s;}
}
