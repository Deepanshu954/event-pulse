# Contributing to EventPulse

## Local Prerequisites
- Java 21+ JDK (tested with OpenJDK 21 bytecode target on JDK 27)
- Node.js 20+ (tested on Node 22)
- Docker & Docker Compose v2 (required for PostgreSQL runtime & Testcontainers tests)

## Workflow & Engineering Standards
1. **TDD Discipline**: Follow `Red -> Green -> Refactor` commits (`test:` -> `feat:` -> `refactor:`).
2. **Branching**: Branch from `main` using `feat/<scope>` or `fix/<scope>`.
3. **Commit Format**: Use Conventional Commits and append the AI co-author trailer when AI tools assisted.
4. **Pre-PR Verification**:
   ```bash
   cd backend && ./mvnw clean verify -B
   cd ../frontend && npm ci && npm run build && npm run lint && npm run test:coverage && npm audit --omit=dev
   ```
