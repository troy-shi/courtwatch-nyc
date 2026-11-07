# CourtWatch NYC

Tennis court schedule synchronization and attendance reporting for Fort Greene Park. Final project for Introduction to Java (CS6103).

## Status

Proposal stage. The application code has not been written yet, so there is nothing to run or deploy. The proposal is in [docs/proposal](docs/proposal/CourtWatch_NYC_Proposal_V10.docx).

## Planned stack

- Java 17+ with Spring Boot
- PostgreSQL through JDBC
- HTML, CSS, and JavaScript client

## Set up on another computer

1. Install Git and the GitHub CLI, then sign in:

   ```bash
   gh auth login
   ```

2. Clone the private repository:

   ```bash
   gh repo clone troy-shi/courtwatch-nyc
   ```

3. Create local configuration:

   ```bash
   cd courtwatch-nyc
   cp .env.example .env
   ```

Build, database, and run commands will be added here with the first working version.

## Data rules

Do not commit `.env`, passwords, keys, real sheet photographs, or real names and permit numbers. Use synthetic data only.
