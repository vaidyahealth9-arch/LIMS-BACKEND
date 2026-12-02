# Vaidya LIMS Backend (`lims-backend`) — Agent Instructions

> Inherits root rules from [`../../AGENTS.md`](file:///../../AGENTS.md).

## 1. Stack & Layering
- **Tech:** Java 21, Spring Boot 3, Spring Data JPA / Hibernate, PostgreSQL (`lims-postgres:5432`), Maven.
- **Layering Law:** `Controller` → `Service` → `Repository` → `Model` (`entity`).
  - Controllers (`com.halo.lims.controller.*`) MUST NOT contain business logic or direct repository queries.
  - Services (`com.halo.lims.service.*`) own `@Transactional` boundaries, multi-tenant authorization (`SecurityService.isUserInOrganization(...)`), and DTO mapping.

## 2. Clinical Catalog, Reference Ranges & Pricing Rules
- **3-Tier Catalog Resolution:** Always prefer branch/organization overrides before falling back to global master definitions (`Test`, `TestAnalyte`, `ReferenceRange`, `InterpretationRule`).
- **Age & Gender Matching:** Any `ReferenceRange` evaluation MUST filter by patient **gender** and **age** (in days/years) rather than picking `ranges.get(0)`.
- **Interpretation Rules:** Evaluate analyte-level and test-level interpretation rules in priority order on observation create/update, while preserving pathologist manual overrides.
- **Billing Integrity:** Package orders and test line items must snapshot prices at order/bill time so later tariff updates never alter historical invoices.

## 3. Testing & Verification
- Add/update JUnit 5 + Mockito unit tests under `src/test/java/com/halo/lims/...` for every service change.
- Run targeted tests via Maven before deploying: `mvn -f pom.xml test -Dtest=<TestClass>`.
