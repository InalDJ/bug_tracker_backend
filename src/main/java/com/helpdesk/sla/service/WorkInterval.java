package com.helpdesk.sla.service;

import java.time.LocalTime;

public record WorkInterval(LocalTime from, LocalTime to) {
}
