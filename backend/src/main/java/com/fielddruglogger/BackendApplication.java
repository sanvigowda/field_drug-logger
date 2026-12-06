package com.fielddruglogger;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
// Runs PendingAnalysisWorker's retries in the background.
@EnableScheduling
public class BackendApplication {

	public static void main(String[] args) {
		// The server works in UTC, whatever the machine's own zone is. Times are
		// stored as UTC, and the frontend shows them in local time (IST).
		// This also avoids Windows reporting the legacy zone name
		// "Asia/Calcutta", which Postgres 17 rejects when connecting.
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
		SpringApplication.run(BackendApplication.class, args);
	}

}
