-- AutoTradutor, por Kauan (kkauanh) — https://github.com/kkauanh/autotradutor
-- SPDX-License-Identifier: LGPL-3.0-only
-- Termo adicional (crédito do autor): veja NOTICE.md. Mantenha este aviso.
-- Sugestões de tradução (da comunidade e, depois, do Pacote do Gemini).
CREATE TABLE sugestoes (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  en          TEXT    NOT NULL,                       -- texto original em inglês
  pt          TEXT    NOT NULL,                       -- tradução sugerida
  chave       TEXT,                                   -- uma chave de exemplo (contexto)
  autor_uuid  TEXT,                                   -- NULL quando a fonte é o Gemini
  autor_nome  TEXT,
  fonte       TEXT    NOT NULL DEFAULT 'comunidade',  -- comunidade | gemini
  estado      TEXT    NOT NULL DEFAULT 'ativa',       -- ativa | aprovada | oculta | removida
  votos       INTEGER NOT NULL DEFAULT 0,
  denuncias   INTEGER NOT NULL DEFAULT 0,
  criada_em   INTEGER NOT NULL,
  UNIQUE (en, pt)
);
CREATE INDEX sugestoes_estado ON sugestoes (estado, votos DESC);
CREATE INDEX sugestoes_en ON sugestoes (en);

-- 1 voto por conta por texto em inglês (pode trocar de sugestão).
CREATE TABLE votos (
  uuid        TEXT    NOT NULL,
  en          TEXT    NOT NULL,
  sugestao_id INTEGER NOT NULL,
  em          INTEGER NOT NULL,
  PRIMARY KEY (uuid, en)
);

CREATE TABLE denuncias (
  uuid        TEXT    NOT NULL,
  sugestao_id INTEGER NOT NULL,
  em          INTEGER NOT NULL,
  PRIMARY KEY (uuid, sugestao_id)
);

CREATE TABLE banidos (
  uuid   TEXT PRIMARY KEY,
  motivo TEXT,
  em     INTEGER NOT NULL
);

-- Contadores de limite (por hash de IP ou por conta), com janela de tempo.
CREATE TABLE limites (
  chave    TEXT    PRIMARY KEY,
  janela   INTEGER NOT NULL,
  contagem INTEGER NOT NULL
);

-- O aprovadas.json pronto, numa linha só: cada download lê 1 linha do banco.
CREATE TABLE publicacao (
  id         INTEGER PRIMARY KEY CHECK (id = 1),
  json       TEXT    NOT NULL,
  versao     INTEGER NOT NULL
);
