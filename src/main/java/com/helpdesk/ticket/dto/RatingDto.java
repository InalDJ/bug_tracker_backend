package com.helpdesk.ticket.dto;

import java.time.Instant;

public record RatingDto(int score, String comment, Instant ratedAt) {
}
