package scaler.project.ecommercemasterbackendproject.configs;

import jakarta.servlet.http.HttpServletRequest;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webmvc.ui.SwaggerIndexPageTransformer;
import org.springdoc.webmvc.ui.SwaggerIndexTransformer;
import org.springdoc.webmvc.ui.SwaggerWelcomeCommon;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.resource.ResourceTransformerChain;
import org.springframework.web.servlet.resource.TransformedResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Configuration
public class SwaggerAutoAuthorizeConfig {

    // the endpoints that answer with a fresh accessToken
    static final String RESPONSE_INTERCEPTOR = """
            responseInterceptor: function (res) {
                try {
                  var path = new URL(res.url, window.location.origin).pathname;
                  var token = res.ok && res.body && res.body.accessToken;
                  if (token && /^\\/auth\\/(login|refresh|customer\\/login|customer\\/token)$/.test(path)) {
                    (window.ui.authActions.authorizeWithPersistOption || window.ui.authActions.authorize)({
                      bearerAuth: { name: "bearerAuth", schema: { type: "http", scheme: "bearer" }, value: token }
                    });
                  }
                } catch (e) { /* never break the response */ }
                return res;
              },
            """;

    static final String ANCHOR = "\"configUrl\"";

    @Bean
    public SwaggerIndexTransformer indexPageTransformer(SwaggerUiConfigProperties swaggerUiConfig,
                                                        SwaggerUiOAuthProperties swaggerUiOAuthProperties,
                                                        SwaggerWelcomeCommon swaggerWelcomeCommon,
                                                        ObjectMapperProvider objectMapperProvider) {
        return new AutoAuthorizeIndexTransformer(swaggerUiConfig, swaggerUiOAuthProperties, swaggerWelcomeCommon, objectMapperProvider);
    }

    static class AutoAuthorizeIndexTransformer extends SwaggerIndexPageTransformer {

        AutoAuthorizeIndexTransformer(SwaggerUiConfigProperties swaggerUiConfig,
                                      SwaggerUiOAuthProperties swaggerUiOAuthProperties,
                                      SwaggerWelcomeCommon swaggerWelcomeCommon,
                                      ObjectMapperProvider objectMapperProvider) {
            super(swaggerUiConfig, swaggerUiOAuthProperties, swaggerWelcomeCommon, objectMapperProvider);
        }

        @Override
        public Resource transform(HttpServletRequest request, Resource resource, ResourceTransformerChain chain) throws IOException {
            Resource transformed = super.transform(request, resource, chain);
            if (!"swagger-initializer.js".equals(resource.getFilename())) {
                return transformed;
            }
            String script = new String(transformed.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int anchor = script.indexOf(ANCHOR);
            // a different Swagger UI version: serve it unchanged rather than break the page
            if (anchor < 0 || script.contains("responseInterceptor")) {
                return transformed;
            }
            String withInterceptor = script.substring(0, anchor) + RESPONSE_INTERCEPTOR + "\n  " + script.substring(anchor);
            return new TransformedResource(resource, withInterceptor.getBytes(StandardCharsets.UTF_8));
        }
    }
}
