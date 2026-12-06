CREATE TABLE reviews (
    id UUID PRIMARY KEY,
    public_id TEXT NOT NULL UNIQUE
        CHECK (public_id ~ '^[a-z0-9]{6,}$'),
    reviewed_term TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    last_status_changed_by VARCHAR(255) CHECK (btrim(last_status_changed_by) <> ''),
    assignee VARCHAR(255) CHECK (btrim(assignee) <> ''),
    editing_locked BOOLEAN NOT NULL DEFAULT FALSE CHECK (NOT editing_locked OR (assignee IS NOT NULL AND status = 'IN_PROGRESS')),
    type VARCHAR(16) NOT NULL,
    matched_entry_id INTEGER,
    meaning_already_exists BOOLEAN,
    stage VARCHAR(32) NOT NULL DEFAULT 'CHECKING_TEZAURS'
        CHECK (stage IN ('CHECKING_TEZAURS', 'CHECKING_USAGE', 'DRAFTING')),
    usage_decision VARCHAR(32)
        CHECK (usage_decision IN ('USED', 'NOT_CONFIRMED', 'INVENTED')),
    usage_note TEXT,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_review_status CHECK (
        status IN (
            'NEW', 'READY_FOR_REVIEW', 'GARBAGE', 'COMPLETED', 'IN_PROGRESS',
            'INVENTED', 'ALREADY_EXISTS', 'INSUFFICIENT_DATA', 'NEEDS_EXPERT'
        )
    ),
    CONSTRAINT ck_review_type CHECK (type IN ('UNKNOWN', 'ENTRY', 'SENSE')),
    CONSTRAINT ck_review_type_match CHECK (
        (type IN ('UNKNOWN', 'ENTRY') AND matched_entry_id IS NULL)
        OR (type = 'SENSE' AND matched_entry_id IS NOT NULL)
    )
);

CREATE TABLE review_suggestions (
    source_suggestion_id INTEGER PRIMARY KEY,
    review_id UUID NOT NULL REFERENCES reviews (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_review_suggestions_by_review
    ON review_suggestions (review_id);

CREATE TABLE entries (
    id UUID PRIMARY KEY,
    review_id UUID NOT NULL UNIQUE REFERENCES reviews (id) ON DELETE CASCADE,
    heading VARCHAR(255) NOT NULL,
    homonym_no INTEGER NOT NULL,
    type VARCHAR(32) NOT NULL CHECK (type IN ('WORD', 'MULTIWORD_EXPRESSION', 'WORD_PART')),
    etymology TEXT,
    normative_comment TEXT,
    scientific_name TEXT,
    source TEXT,
    notes TEXT,
    flags JSONB NOT NULL DEFAULT '{}'::jsonb,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_review_entries_heading_not_blank CHECK (btrim(heading) <> ''),
    CONSTRAINT ck_review_entries_homonym_no CHECK (homonym_no >= 1)
);

CREATE TABLE lexemes (
    id UUID PRIMARY KEY,
    entry_id UUID NOT NULL REFERENCES entries (id) ON DELETE CASCADE,
    lemma VARCHAR(255) NOT NULL,
    primary_lexeme BOOLEAN NOT NULL,
    role_id INTEGER NOT NULL,
    paradigm_id INTEGER,
    stem1 TEXT,
    stem2 TEXT,
    stem3 TEXT,
    pronunciations JSONB NOT NULL DEFAULT '[]'::jsonb,
    flags JSONB NOT NULL DEFAULT '{}'::jsonb,
    order_no INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_review_lexemes_lemma_not_blank CHECK (btrim(lemma) <> '')
);

CREATE INDEX ix_review_lexemes_entry
    ON lexemes (entry_id);

CREATE TABLE senses (
    id UUID PRIMARY KEY,
    review_id UUID NOT NULL REFERENCES reviews (id) ON DELETE CASCADE,
    parent_sense_id UUID REFERENCES senses (id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED,
    gloss TEXT NOT NULL,
    generated_definition TEXT,
    model_reason TEXT,
    model_sense_type TEXT,
    model_confidence DOUBLE PRECISION,
    approved BOOLEAN NOT NULL DEFAULT FALSE,
    existing_sense_id INTEGER,
    order_no INTEGER NOT NULL,
    flags JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_review_senses_gloss_not_blank CHECK (btrim(gloss) <> '')
);

CREATE INDEX ix_review_senses_by_review
    ON senses (review_id, order_no);

CREATE TABLE examples (
    id UUID PRIMARY KEY,
    review_id UUID NOT NULL REFERENCES reviews (id) ON DELETE CASCADE,
    sense_id UUID REFERENCES senses (id) ON DELETE SET NULL,
    approved BOOLEAN NOT NULL DEFAULT FALSE,
    source VARCHAR(16) NOT NULL CHECK (source IN ('CORPUS', 'EXTERNAL')),
    corpus VARCHAR(32),
    token_number BIGINT CHECK (token_number >= 0),
    search_query VARCHAR(255) NOT NULL,
    citation TEXT NOT NULL,
    match_start INTEGER,
    match_end INTEGER,
    model_noise_code TEXT,
    model_noise_reason TEXT,
    url TEXT CHECK (source <> 'EXTERNAL' OR url IS NOT NULL),
    reference TEXT,
    note TEXT,
    created_by VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_review_examples_by_review ON examples (review_id, created_at);

CREATE INDEX ix_review_examples_sense ON examples (sense_id);

CREATE UNIQUE INDEX ix_review_examples_occurrence
    ON examples (review_id, corpus, token_number);
