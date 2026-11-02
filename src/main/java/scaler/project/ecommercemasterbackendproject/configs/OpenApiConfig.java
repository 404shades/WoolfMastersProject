package scaler.project.ecommercemasterbackendproject.configs;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

// Swagger UI at /swagger-ui.html, the raw spec at /v3/api-docs.
// Which endpoints need a token is marked on the controllers (@SecurityRequirement), the common
// error responses are added here by one rule for all endpoints, so the controllers only describe
// what is special about them
@Configuration
public class OpenApiConfig {
    public static final String BEARER_AUTH = "bearerAuth";
    private static final String PROBLEM = "ProblemDetail";

    @Bean
    public OpenAPI ecommerceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Ecommerce Master Backend API")
                        .version("v1")
                        .description("""
                                Backend of a multi-vendor shop: catalog, cart, orders, payments (Multiple payment providers including Razorpay and Cashfree) and order emails.

                                **Logging in**
                                - Customers: `POST /auth/customer/signup` (password of 15+ characters), open the confirmation email from Auth0
                                  (check spam), then `POST /auth/customer/login` (email and password).
                                - Or Oauth2.0 Social Login (Google): open [/auth/customer/oauth2/authorization/google](/auth/customer/oauth2/authorization/google)
                                  in this browser. After the Google login you land on a page that shows your access token.
                                - Admin and sellers: `POST /auth/login`.
                                - Every login returns an `accessToken`. Click **Authorize** and paste it (without "Bearer").
                                  When it expires, `POST /auth/refresh` gives a new one.

                                **Roles**: `CUSTOMER` shops, `VENDOR` sells (and can shop too), `ADMIN` manages users, sellers and orders.
                                """))
                .components(new Components()
                        // the Authorize button in swagger ui, to paste the jwt
                        .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("The accessToken from a login response")))
                // the order the sections are shown in
                .tags(List.of(
                        tag("Auth", "Sign up, log in, refresh and log out. No token needed"),
                        tag("Products", "Browse and search the catalog (public). Sellers and admin add and change products"),
                        tag("Cart", "The customer's cart. Role: CUSTOMER"),
                        tag("Orders", "Checkout, see and cancel own orders. An order must be paid within 30 minutes or it expires. Role: CUSTOMER"),
                        tag("Payments", "Pay for an order through the configured provider and confirm it. Role: CUSTOMER"),
                        tag("Seller orders", "Order items a seller has to ship. Role: VENDOR"),
                        tag("Users", "The logged in user's own account, profiles and linked logins"),
                        tag("Admin", "Manage users, approve sellers, see all orders. Role: ADMIN"),
                        tag("Payment webhooks", "Called by Cashfree and Razorpay, not by apps. Checked by signature, not by token")));
    }

    // The error responses every endpoint can give, added by rule instead of on every method:
    // needs a token -> 401 and 403, takes input -> 400, has an id in the path -> 404.
    // An endpoint that documents one of these itself keeps its own text
    @Bean
    public OpenApiCustomizer commonErrorResponses() {
        return openApi -> {
            // added here and not on the OpenAPI bean: springdoc replaces the bean's schemas with the ones it generates
            openApi.getComponents().addSchemas(PROBLEM, problemDetailSchema());
            openApi.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
                boolean secured = operation.getSecurity() != null && !operation.getSecurity().isEmpty();
                boolean takesInput = operation.getRequestBody() != null
                        || (operation.getParameters() != null && !operation.getParameters().isEmpty());
                if (takesInput) {
                    addIfMissing(operation, "400", "Invalid input: a field failed validation, or a value has the wrong type");
                }
                if (secured) {
                    addIfMissing(operation, "401", "No token, or the token is invalid or expired");
                    addIfMissing(operation, "403", "Logged in, but this role (or this user) can't do that");
                }
                if (path.contains("{")) {
                    addIfMissing(operation, "404", "Nothing with this id (or it belongs to someone else)");
                }
                problemBodyForErrors(operation);
            }));
        };
    }

    private void addIfMissing(Operation operation, String status, String description) {
        ApiResponses responses = operation.getResponses();
        if (!responses.containsKey(status)) {
            responses.addApiResponse(status, problem(description));
        }
    }

    // errors a controller documents itself (@ApiResponse with only a description) get the same body.
    // springdoc would show the method's return type there (ex: an Order for a 409), which is wrong:
    // every error comes back as a ProblemDetail
    private void problemBodyForErrors(Operation operation) {
        operation.getResponses().forEach((code, response) -> {
            if (code.startsWith("4") || code.startsWith("5")) {
                response.setContent(problem(response.getDescription()).getContent());
            }
        });
    }

    public static ApiResponse problem(String description) {
        return new ApiResponse()
                .description(description)
                .content(new Content().addMediaType("application/problem+json",
                        new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM))));
    }

    private static Schema<?> problemDetailSchema() {
        return new ObjectSchema()
                .description("Error body. Some errors add more fields, ex: errorCode, available")
                .addProperty("type", new StringSchema().example("about:blank"))
                .addProperty("title", new StringSchema().example("Invalid Order State"))
                .addProperty("status", new IntegerSchema().example(409))
                .addProperty("detail", new StringSchema().example("This order is EXPIRED, it can't be paid"))
                .addProperty("instance", new StringSchema().example("/orders/3f2a9c1e-0000-0000-0000-000000000000/payments"));
    }

    private static Tag tag(String name, String description) {
        return new Tag().name(name).description(description);
    }
}
