package com.helpdesk.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

class JsonBodyLimitIT extends IntegrationTestBase {

	@Value("${local.server.port}")
	private int port;

	@Test
	void chunkedBodyAboveLimit() throws Exception {
		HttpResponse<String> response = loginChunked(
				"{\"username\":\"" + "a".repeat(1_048_600) + "\",\"password\":\"x\"}");

		assertThat(response.statusCode()).isEqualTo(413);
		assertThat(response.body()).contains("\"code\":\"MALFORMED_REQUEST\"");
	}

	@Test
	void smallChunkedBody() throws Exception {
		HttpResponse<String> response = loginChunked("{\"username\":\"nobody\",\"password\":\"Wrong2026\"}");

		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(response.body()).contains("\"code\":\"INVALID_CREDENTIALS\"");
	}

	// Длина потока неизвестна, поэтому тело уходит chunked без Content-Length
	private HttpResponse<String> loginChunked(String json) throws IOException, InterruptedException {
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/login"))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes)))
				.build();
		try (HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
			return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
	}
}
