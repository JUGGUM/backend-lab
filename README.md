# Backend Lab

백엔드 시스템의 성능, 데이터 정합성, 분산 환경의 동시성 문제, 장애 복구를 직접 실험하고 검증하는 개인 기술 연구 저장소입니다.

## 목표

- 기술적 문제를 재현하고 병목의 원인을 측정한다.
- 여러 설계 대안을 동일한 기준으로 비교하고 선택 근거와 트레이드오프를 기록한다.
- 트래픽 증가, 다중 인스턴스, 장애 상황에서 시스템의 한계와 동작을 검증한다.
- 실험 결과를 바탕으로 실제 서비스에서의 적용 조건과 한계를 정리한다.

## 실험 로드맵

| Lab | 주제 | 핵심 검증 항목 | 진행 상태 |
| --- | --- | --- | --- |
| 01 | Concurrency Control | 바우처 초과 발급, 비관적 락과 낙관적 락, 재시도, 락 경합 | 구현 및 재현 가능 |
| 02 | Load Testing | TPS, p95/p99, 오류율, 커넥션 풀, 단일·다중 인스턴스 성능 비교 | 예정 |
| 03 | Distributed Rate Limiting | JVM 내부 카운터, DB 행 잠금, Redis/Lua 원자적 처리, 저장소 장애 | 예정 |
| 04 | Transactional Outbox | 발송 의도 영속화, SKIP LOCKED, 재시도, 중단된 작업 복구, 멱등성 | 예정 |
| 05 | Kafka and Event Processing | Partition, Consumer Group, 중복 처리, DLQ, Consumer Lag, Outbox 연동 | 예정 |
| 06 | MSA Resilience | REST API 연동, Timeout, Retry, Circuit Breaker, 장애 격리 및 보상 처리 | 예정 |
| 07 | Observability | Micrometer, Prometheus, Grafana, OpenTelemetry, 로그·메트릭·트레이스 분석 | 예정 |
| 08 | Deployment and Scaling | Docker, 로드밸런싱, 로컬 Kubernetes, 롤링 배포, 수평 확장 | 예정 |

## 기술 환경 (예정)

- **Application**: Java 21, Spring Boot, Gradle
- **Data**: PostgreSQL, Redis, Kafka
- **Infrastructure**: Docker Compose, 로컬 Kubernetes
- **Testing**: JUnit 5, Testcontainers, k6
- **Observability**: Micrometer, Prometheus, Grafana, OpenTelemetry

각 기술은 해당 실험에서 실제로 필요한 시점에 도입합니다. 구체적인 버전과 실행 방법은 실험별 문서에 기록합니다.

## 실험 방법

1. **문제 정의** — 관찰하려는 문제와 검증할 조건을 명확히 한다.
2. **가설 수립** — 원인과 예상되는 결과를 정리한다.
3. **대안 비교** — 해결 방식의 장점, 비용, 제약 조건을 비교한다.
4. **구현 및 재현** — 최소한의 환경에서 문제를 재현하고 개선안을 구현한다.
5. **측정 및 검증** — 기능적 정합성과 성능을 구분하여 검증한다.
6. **결과 분석** — 실제 관측값과 가설을 비교하고 기술적 한계를 기록한다.

## 측정 원칙

- 동일한 데이터셋, 부하 조건 및 인프라 자원에서 비교한다.
- 초기 상태, 워밍업, 반복 횟수, 측정 도구 및 실행 환경을 명시한다.
- 평균값뿐 아니라 지연 분포(p95/p99), 처리량, 실패율과 자원 사용량을 함께 확인한다.
- 예상 수치와 실측 수치를 구분하고, 측정하지 않은 결과를 성과로 기록하지 않는다.
- 정합성 검증에서는 성공·실패 요청 수뿐 아니라 실제 저장된 데이터의 불변 조건을 확인한다.

## 실험별 README 구성

- 실험 목적 및 문제 상황
- 가설과 비교 대안
- 환경 및 실행 방법
- 측정 지표와 실제 결과
- 결과 해석과 트레이드오프
- 검증 범위, 한계 및 추가 실험
- 실무 적용 시 고려사항

## 운영 및 보안 원칙

- 회사의 소스 코드, 운영 데이터, 내부 명칭 또는 인증정보를 사용하지 않는다.
- 모든 실험은 합성 데이터와 개인이 관리하는 테스트 환경에서 수행한다.
- 실제 운영 서비스의 성과와 개인 실험에서 관측한 결과를 명확히 구분한다.
- AI 도구는 대안 탐색과 구현을 보조하는 데 활용하며, 설계 판단과 결과 검증은 직접 수행한다.

## 실행 방법

Java 21과 Docker Compose v2가 필요합니다. 저장소 루트에서 Lab 01 빌드와 PostgreSQL 통합 테스트를 실행합니다.

```sh
./gradlew :labs:lab-01-concurrency:build
```

Compose 기동, API 호출, 벤치마크 및 결과 해석은 [Lab 01 문서](labs/lab-01-concurrency/README.md)를 참고하세요. 추후 실험은 `labs/` 아래에 독립 Gradle 모듈로 추가하고, 필요한 경우 모듈별 Compose와 테스트 데이터를 둡니다.

## 현재 진행 상황

**Lab 01 — Concurrency Control**을 구현했습니다. Lab 02부터는 로드맵에 있습니다.
