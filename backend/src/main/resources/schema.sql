CREATE TABLE IF NOT EXISTS forecast_run (
    run_time   TIMESTAMP WITH TIME ZONE PRIMARY KEY,
    complete   BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS synoptic_field (
    run_time TIMESTAMP WITH TIME ZONE NOT NULL,
    param    VARCHAR(16) NOT NULL,
    step     INT NOT NULL,
    data     BLOB NOT NULL,
    PRIMARY KEY (run_time, param, step),
    FOREIGN KEY (run_time) REFERENCES forecast_run (run_time) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS forecast_field (
    run_time TIMESTAMP WITH TIME ZONE NOT NULL,
    param    VARCHAR(16) NOT NULL,
    step     INT NOT NULL,
    data     BLOB NOT NULL,
    PRIMARY KEY (run_time, param, step),
    FOREIGN KEY (run_time) REFERENCES forecast_run (run_time) ON DELETE CASCADE
);
