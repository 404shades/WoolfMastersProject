package scaler.project.ecommercemasterbackendproject.configs;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import scaler.project.ecommercemasterbackendproject.services.TokenService;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // Customer google login (oauth2 authorization code flow with auth0).
    // It is a separate chain because it needs a short lived session: between sending the
    // customer to google and the callback, spring has to remember state, nonce and the pkce
    // verifier. Everything else stays stateless in the chain below.
    // Order 1 so these urls are matched here first.
    @Bean
    @Order(1)
    public SecurityFilterChain socialLoginFilterChain(HttpSecurity http,
                                                      ClientRegistrationRepository clientRegistrationRepository,
                                                      SocialLoginSuccessHandler successHandler,
                                                      SocialLoginFailureHandler failureHandler) throws Exception {
        http
                .securityMatcher("/auth/customer/oauth2/**")
                // both urls are GET redirects, the state param is what protects the callback
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                // the logged in user is not kept in the session, the client gets our jwt instead
                .securityContext(context -> context.securityContextRepository(new RequestAttributeSecurityContextRepository()))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .oauth2Login(oauth2 -> oauth2
                        .authorizationEndpoint(endpoint -> endpoint
                                .baseUri(Auth0ClientConfig.AUTHORIZATION_BASE_URI)
                                .authorizationRequestResolver(new Auth0AuthorizationRequestResolver(
                                        clientRegistrationRepository,
                                        Auth0ClientConfig.AUTHORIZATION_BASE_URI,
                                        Auth0ClientConfig.SOCIAL_CONNECTIONS)))
                        .redirectionEndpoint(endpoint -> endpoint.baseUri(Auth0ClientConfig.CALLBACK_BASE_URI + "/*"))
                        // we don't call auth0 apis later, so its access token is not kept in memory for every login
                        .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                        .successHandler(successHandler)
                        .failureHandler(failureHandler));

        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   TokenService tokenService,
                                                   UserDetailsService userDetailsService,
                                                   ProblemDetailSecurityErrors securityErrors) throws Exception {
        JwtAuthenticationFilter jwtAuthenticationFilter = new JwtAuthenticationFilter(tokenService, userDetailsService);

        http
                // no cookies/sessions, every request carries its own token so csrf is not needed
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/auth/**", "/error").permitAll()
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        // the container and the hosting platform check this, only up/down is shown
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        // payment providers have no jwt, have made htis public so payment providers can call this webhook endpoint to verify payments
                        .requestMatchers(HttpMethod.POST, "/payments/webhooks/**").permitAll()
                        // the checkout page works with the payment's random id (a payment link), no login
                        .requestMatchers(HttpMethod.GET, "/payments/checkout.html", "/payments/checkout/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/payments/checkout/*/refresh").permitAll()
                        // has to be above the public GET rule, rules are checked top to bottom
                        .requestMatchers(HttpMethod.GET, "/products/my").hasAnyRole("ADMIN", "VENDOR")
                        // anyone can browse the catalog, only admin and vendor can change it.
                        // which product a vendor can change is checked in SelfProductService
                        .requestMatchers(HttpMethod.GET, "/products/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/products/**").hasAnyRole("ADMIN", "VENDOR")
                        .requestMatchers(HttpMethod.PUT, "/products/**").hasAnyRole("ADMIN", "VENDOR")
                        .requestMatchers(HttpMethod.PATCH, "/products/**").hasAnyRole("ADMIN", "VENDOR")
                        .requestMatchers(HttpMethod.DELETE, "/products/**").hasAnyRole("ADMIN", "VENDOR")
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        // vendors have the CUSTOMER role too, so they can shop. admin only manages
                        .requestMatchers("/cart/**", "/cart").hasRole("CUSTOMER")
                        .requestMatchers("/orders/**", "/orders").hasRole("CUSTOMER")
                        // whose items a seller can see or ship is checked in SelfOrderFulfilmentService
                        .requestMatchers("/vendor/**").hasAnyRole("VENDOR", "ADMIN")
                        .requestMatchers("/users/me/customer-profile").hasRole("CUSTOMER")
                        // which accounts can be linked (auth0 ones only) is checked in SelfAccountLinkingService
                        .requestMatchers("/users/me/linked-accounts/**").hasRole("CUSTOMER")
                        // customers apply to become vendors, the rest of vendor-profile is for vendors
                        .requestMatchers(HttpMethod.POST, "/users/me/vendor-profile").hasRole("CUSTOMER")
                        .requestMatchers("/users/me/vendor-profile").hasRole("VENDOR")
                        .anyRequest().authenticated()
                )
                // 401 for a missing or bad token (spring would send 403), and both 401 and 403 with a
                // ProblemDetail body like every other error
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(securityErrors)
                        .accessDeniedHandler(securityErrors))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }
}
