CREATE TABLE subscriptions (
                               id                        UUID         PRIMARY KEY,
                               user_id                   UUID         NOT NULL,
                               plan                      VARCHAR(32)  NOT NULL,
                               status                    VARCHAR(32)  NOT NULL,
                               provider                  VARCHAR(64)  NOT NULL,
                               provider_subscription_id  VARCHAR(255),
                               current_period_end        TIMESTAMPTZ,
                               created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
                               updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
                               CONSTRAINT uq_subscriptions_user UNIQUE (user_id),
                               CONSTRAINT fk_subscriptions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
                               CONSTRAINT ck_subscriptions_plan CHECK (plan IN ('FREE', 'PREMIUM')),
                               CONSTRAINT ck_subscriptions_status CHECK (status IN ('ACTIVE', 'TRIALING', 'PAST_DUE', 'CANCELED', 'EXPIRED'))
);

CREATE UNIQUE INDEX uq_subscriptions_provider_sub
    ON subscriptions (provider, provider_subscription_id)
    WHERE provider_subscription_id IS NOT NULL;

