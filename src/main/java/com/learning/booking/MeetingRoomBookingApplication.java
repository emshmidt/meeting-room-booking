package com.learning.booking;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@OpenAPIDefinition(
		info = @Info(
				title = "API бронирования комнат",
				version = "v1",
				description = "При запуске сервер выбирает демонстрационного пользователя "
						+ "по настройке app.demo-user. В профиле memory исходные данные загружаются при каждом "
						+ "запуске. В PostgreSQL записи сохраняются при перезапуске. Аутентификация запланирована."
		)
)
@SpringBootApplication
public class MeetingRoomBookingApplication {

	public static void main(String[] args) {
		SpringApplication.run(MeetingRoomBookingApplication.class, args);
	}

}
