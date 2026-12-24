package com.edu.silva.users;

import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.repositories.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class UsersApplicationTests {

	@Autowired
	private UserRepository userRepository;

	@Test
	void contextLoads() {
	}

	@Test
	void shouldSeedAdminWithCpf() {
		User admin = userRepository.findAnyByEmail("test@test.com").orElseThrow();
		assertEquals("52998224725", admin.getCpf());
	}

}
