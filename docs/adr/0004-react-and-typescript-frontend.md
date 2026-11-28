# ADR 0004: React and TypeScript with Vite for Frontend

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

PHANTOM's web console needs a responsive, type-safe, maintainable UI stack suited for complex telemetry and reliability workflows.

## Decision

Build the frontend (`frontend/`) using **React**, **TypeScript**, and **Vite**, enforced with ESLint and Prettier.

## Consequences

- Fast local development and production bundling via Vite.
- Strict TypeScript checking (`tsc -b`) catches contract and state errors at build time.
