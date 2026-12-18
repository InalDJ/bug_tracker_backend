package com.helpdesk.attachment.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.attachment.service.AttachmentContent;
import com.helpdesk.attachment.service.AttachmentService;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = AttachmentController.class)
@Import(WebSliceTestConfig.class)
class AttachmentControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private AttachmentService service;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	@Test
	void nonMultipartUploadIsMalformed() throws Exception {
		mvc.perform(authorized(post("/api/tickets/5/attachments").contentType(MediaType.APPLICATION_JSON)
				.content("{}")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

		verifyNoInteractions(service);
	}

	@Test
	void contentHasSafeHeaders(@TempDir Path dir) throws Exception {
		Path file = Files.writeString(dir.resolve("file"), "abc");
		String disposition = "attachment; filename*=UTF-8''a.txt";
		when(service.content(any(), eq(7L), eq(false)))
				.thenReturn(new AttachmentContent(file, "text/plain", disposition));

		mvc.perform(authorized(get("/api/attachments/7/content?inline=yes")))
				.andExpect(status().isOk())
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, disposition))
				.andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/plain"))
				.andExpect(content().bytes(bytes(file)));
	}

	private static byte[] bytes(Path file) throws IOException {
		return Files.readAllBytes(file);
	}

	private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder) {
		var user = TestUsers.register(userRepository, 1, UserRole.REQUESTER, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
