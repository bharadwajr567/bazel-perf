package com.perf.order.integration;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class OrderIntegrationTest {

    @LocalServerPort
    private int port;

    private static WireMockServer wireMock;
    private static String createdOrderId;

    @BeforeAll
    static void startWireMock() {
        wireMock = new WireMockServer(8099);
        wireMock.start();
        WireMock.configureFor("localhost", 8099);

        // Stub inventory check — all available
        stubFor(post(urlEqualTo("/api/v1/inventory/check"))
            .willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "items": [{"productId":"PROD-001","availableQuantity":100,"sufficient":true}],
                      "allAvailable": true
                    }
                    """)));

        // Stub inventory reserve — success
        stubFor(post(urlEqualTo("/api/v1/inventory/reserve"))
            .willReturn(aResponse().withStatus(200)
                .withBody("{\"success\":true}")));
    }

    @AfterAll
    static void stopWireMock() { wireMock.stop(); }

    @BeforeEach
    void setUp() { RestAssured.port = port; }

    @Test
    @org.junit.jupiter.api.Order(1)
    @DisplayName("POST /api/v1/orders — creates order and returns 201")
    void createOrder_returns201() {
        createdOrderId = given()
            .contentType(ContentType.JSON)
            .body("""
                {
                  "customerId": "integration-customer-1",
                  "items": [{"productId":"PROD-001","quantity":2,"unitPrice":14.99}]
                }
                """)
        .when()
            .post("/api/v1/orders")
        .then()
            .statusCode(201)
            .body("id", notNullValue())
            .body("status", equalTo("CONFIRMED"))
            .body("totalAmount", equalTo(29.98f))
            .extract().path("id");
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    @DisplayName("GET /api/v1/orders/{id} — retrieves created order")
    void getOrder_returnsOrder() {
        given()
        .when()
            .get("/api/v1/orders/{id}", createdOrderId)
        .then()
            .statusCode(200)
            .body("id", equalTo(createdOrderId))
            .body("customerId", equalTo("integration-customer-1"));
    }

    @Test
    @org.junit.jupiter.api.Order(3)
    @DisplayName("PATCH /api/v1/orders/{id}/status — valid transition to SHIPPED")
    void updateStatus_validTransition() {
        given()
            .contentType(ContentType.JSON)
            .body("{\"status\":\"SHIPPED\"}")
        .when()
            .patch("/api/v1/orders/{id}/status", createdOrderId)
        .then()
            .statusCode(200)
            .body("status", equalTo("SHIPPED"));
    }

    @Test
    @DisplayName("POST /api/v1/orders — validation rejects empty items")
    void createOrder_validationFails() {
        given()
            .contentType(ContentType.JSON)
            .body("""
                {"customerId": "cust-x", "items": []}
                """)
        .when()
            .post("/api/v1/orders")
        .then()
            .statusCode(400)
            .body("message", containsString("Validation"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id} — unknown id returns 404")
    void getOrder_notFound() {
        given()
        .when()
            .get("/api/v1/orders/00000000-0000-0000-0000-000000000000")
        .then()
            .statusCode(404);
    }
}
