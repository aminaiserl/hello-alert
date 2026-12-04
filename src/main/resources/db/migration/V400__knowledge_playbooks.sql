-- Knowledge: team-owned Markdown playbooks and the retrieval index over playbook and postmortem sections.
CREATE EXTENSION IF NOT EXISTS vector;

-- One current version per playbook (editing overwrites it). Archiving is a soft delete.
CREATE TABLE knowledge_playbooks (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams (id),
    title VARCHAR(200) NOT NULL,
    markdown TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ
);

CREATE INDEX ix_knowledge_playbooks_team ON knowledge_playbooks (team_id) WHERE deleted_at IS NULL;

CREATE TABLE knowledge_playbook_services (
    playbook_id UUID NOT NULL REFERENCES knowledge_playbooks (id) ON DELETE CASCADE,
    service_id UUID NOT NULL REFERENCES services (id),
    PRIMARY KEY (playbook_id, service_id)
);

CREATE INDEX ix_knowledge_playbook_services_service ON knowledge_playbook_services (service_id);

-- One row per section of an indexed source (PLAYBOOK or POSTMORTEM). Rows are replaced on every re-index.
-- The embedding is NULL when the embedding model was unavailable; such chunks are found by full text only.
CREATE TABLE knowledge_chunks (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams (id),
    source_type VARCHAR(20) NOT NULL,
    source_id UUID NOT NULL,
    source_title TEXT NOT NULL,
    service_ids UUID[] NOT NULL DEFAULT '{}',
    section_id VARCHAR(20) NOT NULL,
    section_heading TEXT NOT NULL,
    position INT NOT NULL,
    content TEXT NOT NULL,
    embedding vector(1536),
    search_tsv tsvector GENERATED ALWAYS AS (
        to_tsvector('english', source_title || ' ' || section_heading || ' ' || content)
    ) STORED,
    CONSTRAINT uq_knowledge_chunks_section UNIQUE (source_type, source_id, section_id)
);

CREATE INDEX ix_knowledge_chunks_team ON knowledge_chunks (team_id);
CREATE INDEX ix_knowledge_chunks_tsv ON knowledge_chunks USING gin (search_tsv);
CREATE INDEX ix_knowledge_chunks_embedding ON knowledge_chunks USING hnsw (embedding vector_cosine_ops);
