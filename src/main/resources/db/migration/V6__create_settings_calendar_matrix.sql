CREATE TABLE app_setting (
    key        varchar(100)  PRIMARY KEY,
    value      varchar(1000) NOT NULL,
    updated_at timestamptz   NOT NULL DEFAULT now(),
    updated_by bigint        NULL REFERENCES users (id)
);

CREATE TABLE priority_matrix (
    impact   impact_level    NOT NULL,
    urgency  impact_level    NOT NULL,
    priority ticket_priority NOT NULL,
    PRIMARY KEY (impact, urgency)
);

CREATE TABLE work_schedule (
    day_of_week smallint PRIMARY KEY CHECK (day_of_week BETWEEN 1 AND 7),
    is_working  boolean  NOT NULL,
    start_time  time     NULL,
    end_time    time     NULL,
    break_start time     NULL,
    break_end   time     NULL,
    CONSTRAINT ck_work_schedule_hours CHECK (NOT is_working OR (start_time IS NOT NULL AND end_time IS NOT NULL AND start_time < end_time)),
    CONSTRAINT ck_work_schedule_break_pair CHECK ((break_start IS NULL) = (break_end IS NULL)),
    CONSTRAINT ck_work_schedule_break CHECK (break_start IS NULL OR (start_time <= break_start AND break_start < break_end AND break_end <= end_time))
);

CREATE TABLE calendar_exception (
    date        date         PRIMARY KEY,
    is_working  boolean      NOT NULL,
    start_time  time         NULL,
    end_time    time         NULL,
    break_start time         NULL,
    break_end   time         NULL,
    description varchar(255) NULL,
    CONSTRAINT ck_calendar_exception_hours CHECK (NOT is_working OR (start_time IS NOT NULL AND end_time IS NOT NULL AND start_time < end_time)),
    CONSTRAINT ck_calendar_exception_break_pair CHECK ((break_start IS NULL) = (break_end IS NULL)),
    CONSTRAINT ck_calendar_exception_break CHECK (break_start IS NULL OR (start_time <= break_start AND break_start < break_end AND break_end <= end_time))
);
