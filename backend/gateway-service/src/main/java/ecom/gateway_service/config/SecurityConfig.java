package ecom.gateway_service.config;

import static org.springframework.security.config.Customizer.withDefaults;
import static org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers.pathMatchers;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.util.matcher.OrServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;

import reactor.core.publisher.Mono;

@Configuration
public class SecurityConfig {

    private static final String SELLER = "SELLER";
    private static final String CLIENT = "CLIENT";
    private static final String ORDER_PATH = "/orders/{orderId}";
    private static final String REDO_ORDER_PATH = ORDER_PATH + "/redo";
    private static final String ORDER_STATUS_PATH = "/orders/status";
    private static final String CART_PATH = "/cart";
    private static final String CART_PATH_BY_PRODUCTID = "/cart/items/{productId}";
    private static final String PRODUCTS_PATH = "/products";
    private static final String PRODUCTS_PATH_PATTERN = "/products/*";

    @Bean
    @Order(1)
    SecurityWebFilterChain protectedEndpointsSecurity(
            ServerHttpSecurity http,
            Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter) {
        return statelessApi(http)
                .securityMatcher(protectedEndpoints())
                .authorizeExchange(authorize -> authorize
                        .pathMatchers(HttpMethod.GET, CART_PATH).hasRole(CLIENT)
                        .pathMatchers(HttpMethod.GET, "/orders", ORDER_PATH,
                                "/orders/analytics")
                        .hasAnyRole(CLIENT, SELLER)
                        .pathMatchers(HttpMethod.POST, "/cart/items").hasRole(CLIENT)
                        .pathMatchers(HttpMethod.POST, "/orders/checkout", REDO_ORDER_PATH)
                        .hasRole(CLIENT)
                        .pathMatchers(HttpMethod.PATCH, CART_PATH_BY_PRODUCTID).hasRole(CLIENT)
                        .pathMatchers(HttpMethod.PATCH, ORDER_STATUS_PATH)
                        .hasAnyRole(CLIENT, SELLER)
                        .pathMatchers(HttpMethod.DELETE, CART_PATH, CART_PATH_BY_PRODUCTID,
                                ORDER_PATH)
                        .hasRole(CLIENT)
                        .pathMatchers(HttpMethod.POST, PRODUCTS_PATH, "/media/images")
                        .hasRole(SELLER)
                        .pathMatchers(HttpMethod.PUT, PRODUCTS_PATH_PATTERN).hasRole(SELLER)
                        .pathMatchers(HttpMethod.DELETE, PRODUCTS_PATH_PATTERN).hasRole(SELLER)
                        .anyExchange().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .build();
    }

    @Bean
    @Order(2)
    SecurityWebFilterChain publicEndpointsSecurity(ServerHttpSecurity http) {
        return statelessApi(http)
                .authorizeExchange(authorize -> authorize
                        .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .pathMatchers(HttpMethod.POST, "/auth/login", "/auth/register")
                        .permitAll()
                        .pathMatchers(HttpMethod.GET, PRODUCTS_PATH, PRODUCTS_PATH_PATTERN)
                        .permitAll()
                        .pathMatchers(HttpMethod.GET, "/media/images/*", "/media/profile/*")
                        .permitAll()
                        .pathMatchers(HttpMethod.GET, "/ecom-media/**", "/actuator/health")
                        .permitAll()
                        .pathMatchers(HttpMethod.HEAD, "/ecom-media/**").permitAll()
                        .anyExchange().denyAll())
                .build();
    }

    @Bean
    Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authoritiesConverter = new JwtGrantedAuthoritiesConverter();
        authoritiesConverter.setAuthoritiesClaimName("role");
        authoritiesConverter.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter authenticationConverter = new JwtAuthenticationConverter();
        authenticationConverter.setJwtGrantedAuthoritiesConverter(authoritiesConverter);
        return new ReactiveJwtAuthenticationConverterAdapter(authenticationConverter);
    }

    private ServerWebExchangeMatcher protectedEndpoints() {
        return new OrServerWebExchangeMatcher(
                pathMatchers(HttpMethod.GET, "/products/me", "/users/me", CART_PATH, "/orders",
                        ORDER_PATH, "/orders/analytics"),
                pathMatchers(HttpMethod.PATCH, "/users/me", CART_PATH_BY_PRODUCTID, ORDER_STATUS_PATH),
                pathMatchers(HttpMethod.POST, PRODUCTS_PATH, "/media/images", "/media/profile",
                        "/cart/items", "/orders/checkout", REDO_ORDER_PATH),
                pathMatchers(HttpMethod.PUT, PRODUCTS_PATH_PATTERN),
                pathMatchers(HttpMethod.DELETE, PRODUCTS_PATH_PATTERN, CART_PATH,
                        CART_PATH_BY_PRODUCTID, ORDER_PATH));
    }

    private ServerHttpSecurity statelessApi(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .cors(withDefaults())
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .requestCache(ServerHttpSecurity.RequestCacheSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance());
    }
}
