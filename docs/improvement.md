# Kraft 개선 계획과 검증 기록

2026-12-30 · 기준 커밋 `3e51f83` · [운영 안내](operations.md)

**첫 점검 대상은 기존 회원 데이터가 있는 V5 적용 전 DB다.** 닉네임 중복을 정리하는 과정에서 새 중복이 생겨 배포가 중단되는 사례를 재현했다. 빈 DB에 설치하거나 V5 적용이 이미 성공한 환경에서는 이 작업을 건너뛴다. 그다음에는 편집 내용 유실과 댓글 등록 후 잘못된 페이지 이동을 우선 해결한다.

이 문서는 현재 동작, 확인한 문제, 제안하는 변경을 구분한다. 아래 1~9절의 개선안은 2026-12-30에 작업 트리에 적용했다(결과와 남은 일은 "적용 결과" 절). 1~9절의 본문은 적용 전 기준의 계획이다. 우선순위는 단일 서버에서 개인 블로그를 운영한다는 전제에 따른 제안이다.

| 순서 | 적용 시점 | 대상 | 완료 판단 |
|---|---|---|---|
| P0 | 기존 DB에 V5 적용 전 | 1. 닉네임 충돌 | 예상 충돌 0건, 복제본 마이그레이션과 데이터 대조 성공 |
| P1 | 다음 배포 전 | 2. 편집 충돌, 3. 댓글 위치, 4. 폼 제출 | 동시 편집·등록과 스크립트 로드 실패 회귀 테스트 통과 |
| P1 | 운영 공개 전 | 5. 인증 상태, 6. 운영 설정과 복구 | 메일 실패·만료·관리자 복구·운영 설정 누락 검증 |
| P2 | 후속 작업 | 7. 조회와 메모리, 8. 화면·오류·로그, 9. 빌드와 테스트 | 경계값과 운영 지표를 기록하고 자동 검증에 편입 |

## 검토 범위와 실제 검증 결과

Git 추적 경로 100개를 기준으로 작업 트리에 남아 있던 99개와 삭제 상태였던 이 문서의 HEAD 버전을 대조했다. 구성은 메인 Java 57개, 리소스 22개, 테스트 Java 9개, 빌드·도구·환경 파일 10개, 문서 2개다. Wrapper JAR는 엔트리와 Windows 실행 경로를 확인했다. IDE 개인 설정, Git 내부 파일, 캐시, 빌드 산출물과 실행 로그는 소스 집계에서 제외했다.

| 확인 방법 | 결과와 한계 |
|---|---|
| `.\gradlew.bat test --rerun-tasks --console=plain` | JDK 25, Gradle Wrapper 9.9.4, Docker의 MariaDB로 26건 통과. 실패·오류·건너뜀 각 0건 |
| `node --check src/main/resources/static/js/app.js` | 문법 검사 통과. 브라우저 이벤트와 화면 이동은 별도 검증 필요 |
| `docker compose config --quiet` | 구성 해석 성공. 실제 서비스 준비 상태는 미검증 |
| 격리한 MariaDB 11.8.10에서 V1 → 가상 회원 3명 → V5 SQL 실행 | 오류 1062 재현. V2~V4는 글·댓글 DDL이라 이 실험에서 생략했다. Flyway 재시도 절차는 미검증 |

운영 DB, 실제 SMTP, HTTPS 프록시, 관리자 복구 명령과 브라우저 시나리오는 이번에 실행하지 않았다. 아래에서 별도로 재현을 표시하지 않은 항목은 코드 검토에 따른 판단이다.

### 유지할 동작

- 방문자는 공개 글과 댓글을 읽을 수 있다. 가입자는 항상 GUEST다. ADMIN 한 명만 글을 관리하고 회원은 자기 댓글을, 관리자는 모든 댓글을 관리한다. 요청 경로와 서비스 양쪽의 권한 검사, CSRF 검사, 출력 이스케이프를 유지한다.
- 글은 최신순 10개, 댓글은 오래된 순 20개다. 삭제한 댓글은 위치만 유지하며 작성자·내용은 숨기고 표시 건수에서 제외한다. 글 삭제 시 관련 댓글 행은 DB가 함께 삭제한다.
- 메일 코드는 5분 유효하고 오답 5회까지 허용한다. 미사용 코드 재발송 대기는 60초다. 서버 재시작 시 메모리의 코드·세션·요청 제한이 초기화된다.
- 기존 계획서의 인증 전환과 이메일 인증은 이미 반영됐다. 소셜 로그인 재도입, 초안, 검색, 태그 등 신규 기능은 이번 수정 범위에서 제외한다.

## 적용 결과 (2026-12-30)

| 절 | 적용 내용 |
|---|---|
| 1 | 점검 SQL과 상태별 절차를 [운영 안내](operations.md)에 추가. `MigrationTest`가 그 SQL로 충돌·30자·대소문자·여러 그룹을 검사 |
| 2 | V6 `version` 열, 수정·삭제의 버전 필수(누락 400, 충돌 409), 동시 커밋도 409 |
| 3·4 | 등록한 댓글의 페이지·위치로 이동, 작성·수정 폼은 POST이며 스크립트 연결 전에는 버튼 비활성 |
| 5 | 발송 성공 코드만 검증, 재발송 실패 시 직전 코드 유지, 인증 후 가입 기한 10분, 유일 제약만 409, 늦은 응답 무시 |
| 6 | `prod` 필수 설정 검사, 관리자 생성·재설정 입력 분리, 운영 안내의 `try/finally` |
| 7 | 정리 주기 1분과 저장 상한(요청 제한 10만, 인증 1만), 상세 조회 단일 트랜잭션, 범위 밖 페이지 404 |
| 8 | 오류 JSON 통일과 `Retry-After`, 전체 UUID 요청 ID, 예외 로그에서 메시지 제거, 로그인 복귀 목적지, 글자 수 표시 |
| 9 | CI 추가, Wrapper 체크섬, MariaDB 11.8 고정과 준비 상태 검사, 실행별 테스트 로그 정리 |

**확인한 것** — `gradlew test --rerun-tasks` 48건 통과(실패·건너뜀 0), `node --check`, `docker compose config --quiet`. 일회용 MariaDB·Mailpit에서 `prod,admin`의 생성·중복 생성 거부·재설정, 설정 없는 `prod` 기동 거부를 확인했다. 브라우저에서 편집 충돌 시 초안 유지, 21·22번째 댓글 이동, 댓글 수정과 취소 후 초점, 인증 → 가입 → 글의 댓글 페이지로 복귀를 확인했다. 스크립트 비실행 상태는 sandbox iframe에서 확인했다.

**확인하지 않은 것** — 운영 DB의 V5·V6 적용과 복원 훈련, 실제 SMTP, HTTPS 프록시, CI의 실제 실행(Linux 포함, CI/CD는 추후 진행하며 그때까지 수동 실행만 한다).

**추가 확인 (2026-12-30)** — 실제 Tomcat에서 처리되지 않은 예외의 메시지가 로그에 남지 않는 것을 `ContainerExceptionLogTest`로 확인했다. 헤드리스 Chrome에서 스크립트를 25초 늦춘 상태의 글쓰기·댓글·가입 화면(Enter 제출로 이동 없음, 입력 유지), 320·375px 폭의 가로 넘침 없음, 밝은·어두운 테마를 확인했다. 어두운 테마에서 읽기 어려운 삭제 버튼 색은 `app.css`에서 고쳤다. 실제 모바일 기기는 확인하지 않았다.

**남은 결정** — 삭제 댓글 원문의 보존 기간. `(post_id, deleted_at)` 인덱스는 데이터가 쌓인 뒤 측정해 판단한다.

## 1. P0 · V5 실행 전 최종 닉네임을 검사한다

`src/main/resources/db/migration/V5__unique_username.sql:2-7`은 중복 그룹의 최소 ID를 남기고 나머지 이름을 잘라 ID를 붙인다. 이 값이 다른 회원의 기존 이름과 같아질 수 있다.

| 회원 ID | 실행 전 | UPDATE 후 | 결과 |
|---|---|---|---|
| 1 | abc | abc | 그룹의 최초 회원 |
| 2 | abc | abc2 | ID 3과 충돌 |
| 3 | abc2 | abc2 | 원래 이름 유지 |

별도 컨테이너에서 `Duplicate entry 'abc2' for key 'uk_users_username'` 발생 후 재조회했을 때 ID 2의 이름은 이미 바뀌어 있었다. 실패 후 원래 이름이 보존된다고 가정하면 안 된다.

**배포 전 읽기 전용 점검** — V5 대상 DB의 복제본에서 아래 쿼리로 변경 대상과 유지 대상을 함께 비교한다. 실제 DB의 문자 정렬 규칙을 그대로 사용한다.

```sql
WITH ranked AS (
    SELECT id, username, MIN(id) OVER (PARTITION BY username) AS keep_id
    FROM users
), projected AS (
    SELECT id,
           CASE WHEN id = keep_id THEN username
                ELSE CONCAT(LEFT(username, 30 - CHAR_LENGTH(id)), id)
           END AS next_name
    FROM ranked
)
SELECT next_name, COUNT(*) AS member_count, MIN(id) AS first_id, MAX(id) AS last_id
FROM projected
GROUP BY next_name
HAVING COUNT(*) > 1;
```

1. **미적용** — 쓰기를 멈추고 원본을 백업한다. 결과가 있으면 기존 이름을 우선 보존하고, 중복 회원에게만 30자 이내의 미사용 이름을 배정한다. 변경 전후 ID 대응표를 보관하고 전체 후보를 다시 검사한다. 복제본에서 먼저 V5를 통과시킨다.
2. **실패 이력 있음** — 스키마 이력, 실제 인덱스, 원본 대비 이름 변경을 먼저 대조한다. 복제본에서 복구와 재적용을 검증한 뒤 운영에 반영한다. 이력만 정리하거나 UPDATE를 곧바로 반복하지 않는다.
3. **적용 성공** — 배포된 V5 파일과 체크섬을 유지한다. 추가 변경은 새 버전으로 분리한다. V5가 실패하는 DB에는 후속 버전만 추가해도 도달할 수 없다.

**점검 SQL 검증 결과** — 같은 가상 데이터에서 `abc2 / 2 / 2 / 3` 한 행을 검출했다. ID 2를 `abc_2`로 변경하자 결과가 0행이 되었고 V5 유일 제약 추가까지 성공했다.

회귀 테스트에는 빈 DB, 위 3명, 30자 이름, 대소문자 변형, 여러 중복 그룹을 넣는다. 예상 충돌 쿼리가 예시에서 `abc2 / 2 / 2 / 3`을 반환하고 정리 후 0행인지 확인한다. 적용 후 회원 ID·회원 수·관리자 수·글과 댓글의 작성자 참조를 대조한다.

## 2. P1 · 편집 충돌을 사용자에게 알린다

- **근거** — `PostService.java:49-54`는 저장 시점에 글을 다시 읽는다. `PostUpdateRequestDto.java`에는 사용자가 편집을 시작한 버전이 없다. 두 탭에서 같은 글을 열고 차례로 저장하면 늦은 요청이 먼저 저장한 내용을 덮을 수 있다.
- **댓글** — `CommentService.java:55-79`는 읽을 때 삭제 여부를 확인한다. `Comment.java:25-26`의 동적 갱신은 삭제 표시를 되돌리는 문제를 줄이지만, 삭제 직전 읽은 댓글의 본문을 뒤늦게 수정하는 경우까지 판별하지 못한다.
- **변경** — 새 Flyway 버전에서 글·댓글에 기존 행 초기값이 있는 버전 열을 추가한다. 엔티티에 `@Version`을 두고 조회 → 편집 폼 → 수정·삭제 요청에 최초 조회 버전을 전달한다. 서비스가 요청 버전과 DB 버전을 비교하고, 비교 이후 커밋까지의 경합도 처리한다. 이미 삭제된 대상은 404, 버전 충돌은 409로 구분한다.
- **완료 조건** — 두 탭이 같은 버전을 열어 첫 저장이 끝난 뒤 두 번째 저장을 시도하는 경우와 실제 동시 트랜잭션을 모두 검사한다. 충돌 시 초안을 유지하고 최신본을 다시 읽을 수 있게 한다. 삭제가 먼저 완료된 댓글의 내용과 삭제 시각은 바뀌지 않아야 한다.

## 3. P1 · 댓글 등록 후 작성한 댓글로 이동한다

`static/js/app.js:39-47`은 화면을 열 때의 `data-total`에 1을 더한다. 두 사람이 댓글 19개인 화면을 열고 차례로 등록하면 둘 다 1페이지로 이동한다. 두 번째 사용자가 쓴 21번째 댓글은 2페이지에 있다.

- 등록 응답의 댓글 ID를 사용한다. 서버에서 해당 글의 **해당 ID 이하 전체 행 수**를 기준으로 페이지를 계산해 페이지 번호와 ID를 반환한다. 동시 트랜잭션의 커밋 순서가 달라질 수 있으므로 필요하면 등록 커밋 후 별도 조회로 위치를 구한다.
- `post.html`의 목록 항목에 `id="comment-<번호>"`를 지정하고 `?commentPage=2#comment-<번호>`로 이동한다. 위치 계산에는 삭제 표시 행도 포함한다. 제목 옆의 활성 댓글 수는 그대로 둔다.
- 19·20·39·40행, 중간 삭제, 두 브라우저의 순차 등록을 검증한다. 글 자체가 사라지면 404 안내를 표시한다. `CommentTest`의 기존 21개 정렬 테스트에 실제 등록 후 이동 검증을 추가한다.

## 4. P1 · 스크립트 실패 시 본문을 URL에 싣지 않는다

`templates/admin/post-form.html:8-16`과 `templates/post.html:37-46,57-64`의 작성·수정 폼은 전송 방식을 생략했다. `app.js:15-29`가 제출을 가로채기 전에 제출되면 브라우저의 기본 GET 동작으로 제목이나 본문이 주소에 포함될 수 있다.

- 작성·수정 폼에 명시적 POST와 안전한 처리 경로를 지정하거나 처음에는 제출을 비활성화하고 이벤트 연결 후 활성화한다. 스크립트를 사용할 수 없을 때의 안내도 제공한다. 가입 화면에서도 메일 인증에 필요한 스크립트가 로드되지 않으면 이유를 표시한다.
- 브라우저에서 JS 파일 로드를 차단한 상태와 느린 상태로 버튼·Enter 제출을 확인한다. URL과 방문 기록에 초안이 없어야 한다. 정상 상태에서는 CSRF 헤더가 포함된 요청이 한 번만 전송되고 오류 뒤에도 초안이 남아야 한다.

## 5. P1 · 메일 발송과 가입 인증의 상태를 구분한다

| 관찰한 코드 | 영향 | 개선과 검증 |
|---|---|---|
| `EmailVerificationService.java:62-81,90-99`에서 발송 전에 코드를 등록하고 실패 시 `remove(key, fresh)`를 호출한다. 오답 처리 시 저장 객체가 교체된다. | 메일 전송 중 오답이 들어오면 실패 정리 대상과 현재 값이 달라져 재요청이 막힐 수 있다. 재발송 실패 시 직전의 유효 코드도 사라진다. | 발송 시도 ID와 발송 중 상태를 두고 성공한 코드만 검증한다. 같은 시도의 실패만 정리한다. 지연된 모의 발송 중 검증 → 발송 실패 → 재시도 순서를 고정해 검사한다. |
| `SignupApiController.java:49-56`, `AccountController.java:24-31,52-60`은 인증 성공 후 이메일만 세션에 넣는다. | 코드 유효 시간과 인증 완료 후 가입 가능 시간이 다르다. 후자는 별도 기한 없이 세션 수명에 의존한다. | 인증 시각과 정규화된 주소를 함께 저장하고 가입 기한을 명시한다. 예시로 인증 후 10분을 제안한다. 기한 직전·정각, 다른 세션, 닉네임 수정 후 재시도, 가입 성공 후 소진을 검사한다. |
| `AccountService.java:39-46`은 모든 무결성 예외를 닉네임 또는 이메일 중복으로 분류한다. | 다른 제약 위반도 사용자에게 중복 안내로 표시되어 원인 파악이 늦어진다. | 두 유일 제약에 해당하는 충돌만 409로 변환한다. 미분류 오류는 내부 오류로 분리한다. 같은 이메일·같은 닉네임의 동시 가입과 별도 제약 실패를 각각 검사한다. |
| `app.js:55-83`은 입력 변경 시 안내만 지운다. | 이전 주소·닉네임의 늦은 응답이 새 값에 대한 성공으로 표시될 수 있다. 최종 가입 시 서버 검사는 유지된다. | 요청 시작 시 값과 순번을 기록하고 최신 요청 결과만 반영한다. 발송과 검증이 공유하는 상태 영역도 함께 처리한다. 응답 순서를 뒤집은 브라우저 테스트를 추가한다. |

## 6. P1 · 운영 시작과 관리자 복구 절차를 검증한다

- `application.yaml:4-19`의 기본 프로필은 local이다. `application-prod.yaml`에서만 Secure 쿠키와 프록시 헤더 처리, SMTP 인증과 STARTTLS가 켜진다. 배포 스크립트에서 prod 선택과 local 미포함을 확인한다. 웹 프로세스 시작 전 DB 주소, SMTP 호스트·계정·암호·발신자 누락을 검사하고 오류에는 설정 키만 기록한다. 로컬 실행과 메일이 필요 없는 일회성 명령을 따로 시험한다.
- `AdminCommand.java:29-50`은 생성과 재설정 모두에서 가입 폼을 검증한다. 재설정에 필요 없는 닉네임도 영향을 준다. 동작별 필수값을 분리하고 `application-admin.yaml`의 비웹 실행을 유지한다. 존재하지 않는 관리자, 일반 회원, 이미 존재하는 관리자, 잘못된 동작에 대해 변경 없이 실패하는지 검증한다.
- [운영 안내](operations.md)의 재설정 예시는 `KRAFT_ADMIN_ACTION`을 추가하지만 정리 목록에는 빠져 있다. 명령마다 동작을 명시하고 PowerShell의 `try/finally`에서 이메일·암호·동작·닉네임의 임시값을 정리한다. 별도 셸로 실행하고 종료 코드를 확인한다. 재설정 후 웹 앱을 재시작하고 기존 세션 종료와 새 암호 로그인을 확인한다.
- 운영 안내에 기록된 복원 훈련은 로컬 데이터 기준이다. 운영 공개 전에 격리된 복원 대상에서 사용자·관리자·글·댓글·삭제 표시 수, 작성자 참조와 한글·이모지 본문을 대조한다. 소요 시간과 백업 시각을 남긴다. 배포 중단 시 신규 쓰기를 보존하고 DB 호환성을 확인한 뒤 빌드를 되돌린다.

## 7. P2 · 조회와 메모리 사용량을 관리한다

1. **만료 데이터** — `EmailVerificationService.java:56-61`과 `RateLimitFilter.java:65-74`는 항목이 10,000개를 넘을 때 요청마다 전체 맵을 순회한다. 그 이하에서는 만료된 주소 키가 계속 남을 수 있다. 10,000은 상한이 아니다. 요청 처리와 정리 주기를 분리하고 저장 용량과 포화 시 동작을 정한다. 테스트 시계를 주입해 만료 전후와 정리 후 잔여 건수를 검증한다. 활성 제한이 임의로 초기화되지 않게 한다.
2. **상세 조회** — `IndexController.java:25-30`은 글·댓글 페이지·활성 댓글 수를 서로 다른 서비스 호출로 조합한다. 동시 변경 시 목록과 건수가 다를 수 있다. 같은 시점의 일관성이 필요하면 읽기 전용 트랜잭션으로 묶고 실제 격리 수준에서 확인한다. 댓글 수가 많은 글에서 실행 계획과 지연을 측정한 뒤 `(post_id, deleted_at)` 인덱스를 평가한다. 기존 `(post_id, id)`는 정렬에 사용한다.
3. **페이지 범위** — 하한만 1로 보정한다. 마지막 페이지를 넘는 양수와 매우 큰 정수에 대한 처리 기준을 정한다. 빈 첫 페이지는 200, 존재하지 않는 후속 페이지는 404를 제안한다. DB에 넘길 오프셋 범위를 먼저 확인하고 글과 댓글 양쪽에서 같은 규칙을 적용한다.
4. **보존 범위** — 댓글 삭제는 `deleted_at`만 기록한다. 화면에서 가려진 원문과 작성자 참조는 DB와 백업에 남는다. 보존 기간과 정리 기준을 운영 문서에 명시한다. 원문 정리 시 기존 NOT NULL 제약과 삭제 표시 위치, 복원 후 처리 절차를 함께 검토한다.

## 8. P2 · 화면, API 오류, 로그를 한 흐름으로 점검한다

- `ErrorResponses.java:21-33`은 필터 오류 JSON을 직접 조립한다. 고정 문구 전제를 없애고 `ApiError`와 공통 직렬화기를 사용한다. 400·401·403·404·409·429·503 응답에서 상태, 콘텐츠 유형, `code`·`message`·`fieldErrors`를 검증한다. 429는 가능한 경우 남은 대기 시간을 함께 전달한다.
- `RequestLogFilter.java:43-64`의 요청 ID는 UUID 앞 8자다. 장기 조회에서 구분하기 쉽도록 전체 UUID를 헤더와 로그에 동일하게 쓴다. 예외 객체를 그대로 기록하는 경로는 가상 개인정보가 든 예외로 파일과 콘솔 출력을 확인한다. 보안 이벤트 메시지 검사만으로는 예외 원인 체인까지 확인할 수 없다.
- `LoginSuccessHandler.java:23-29`는 세션의 글 ID를 우선한다. 글에서 로그인 화면을 연 뒤 취소하고 일반 로그인으로 돌아오면 이전 목적지가 남을 수 있다. 새 일반 로그인과 실패 후 재시도를 구분하고, 글에서 시작한 경우 댓글 페이지까지 복귀하도록 숫자 매개변수로 제한한다.
- 글 제목·댓글·닉네임은 코드 포인트 수, 본문과 암호 상한은 UTF-8 바이트 수로 검사한다. 화면에도 같은 단위를 표시한다. 한글·이모지 경계, 오류 필드 연결, 키보드 취소 후 초점 복귀, 좁은 화면에서 긴 닉네임 줄바꿈을 확인한다.

## 9. 빌드 및 테스트 계획

Windows에서 Docker를 실행한 뒤 저장소 루트에서 확인한다. 통합 테스트는 별도 MariaDB를 사용하며 메일 발송기는 모의 객체다.

```powershell
docker compose config --quiet
node --check src/main/resources/static/js/app.js
.\gradlew.bat test --rerun-tasks --console=plain
```

| 테스트 파일 | 통과 | 현재 보장 범위 → 추가 검증 |
|---|---:|---|
| AccountTest.java | 4 | 가입 역할 고정·관리자 유일성·로그인 복귀 → 관리자 암호 재설정, 이전 세션과 복귀 목적지 |
| SignupTest.java | 3 | 동일 세션 인증·중복·코드 만료와 오답 → SMTP 실패, 인증 후 기한, 재발송 경계 |
| PostTest.java | 5 | 공개 조회·관리자 CRUD·서비스 권한·목록 쿼리 2회 → 과거 버전 제출, 범위 밖 페이지 |
| CommentTest.java | 8 | 작성자 권한·글 삭제와 등록 경합·CSRF·이스케이프·길이·정렬 → 같은 댓글 수정과 삭제 경합, 작성 후 이동 |
| LoggingTest.java | 4 | 커밋 후 기록·보안 이벤트·MDC·파일 생성 → 예외 원인과 관리자 파일, 실행별 로그 격리 |
| RateLimitTest.java | 1 | 주소와 경로별 차단 → 실제 설정값, 창 경계, 정리 주기와 응답 형식 |
| KraftApplicationTests.java | 1 | 기본 컨텍스트 기동 → prod·admin 조합의 필수값과 종료 상태 |
| IntegrationTest.java | 공통 | 공유 컨테이너와 매 테스트 전체 테이블 초기화. 요청 한도는 1,000으로 완화한다. 병렬 실행 전에 DB와 메모리 상태를 격리한다. |
| LogCapture.java | 공통 | 로거에 수집기를 연결·분리한다. 병렬 테스트에서는 다른 요청 이벤트가 섞이지 않도록 요청 ID로 구분한다. |

CI에는 위 명령과 기존 데이터 업그레이드 검사를 먼저 추가한다. 브라우저 검증은 가입 → 로그인 → 댓글 등록·수정 → 관리자 글 수정 흐름으로 분리한다. 실패 시 테스트 보고서와 민감값을 제거한 진단 자료를 남긴다.

## 부록 · 파일별 검토표

같은 동작을 구현하는 파일은 한 행에 묶었다. Java 경로는 `src/main/java/com/kraft/`, 리소스는 `src/main/resources/` 기준이다. 테스트 9개는 9절에 정리했다.

### 저장소와 실행 환경

| 파일 | 확인 사항과 조치 |
|---|---|
| .gitattributes, .gitignore | 셸 LF·배치 CRLF와 JAR 바이너리 설정을 유지한다. 로컬 덤프와 비밀 설정의 다른 확장자도 커밋 전 검사한다. |
| .run/KraftApplication.run.xml, settings.gradle | 프로젝트 이름 kraft와 로컬 실행 프로필이 일치한다. IDE 밖에서도 같은 프로필로 실행한다. |
| build.gradle | Java 25, Spring Boot 4.2.1, JPA·Flyway·메일·테스트 의존성을 선언한다. 테스트 전용 로그 디렉터리를 실행별로 구분한다. |
| gradlew, gradlew.bat, gradle/wrapper/gradle-wrapper.jar, gradle/wrapper/gradle-wrapper.properties | 두 스크립트가 같은 JAR를 실행한다. 배포 ZIP 체크섬 설정을 추가하고 Linux 실행도 CI에서 검증한다. |
| compose.yaml | DB·Mailpit 포트는 루프백에 바인딩된다. 이미지 버전을 테스트와 맞추고 DB 준비 상태 검사를 명시한다. |
| docs/operations.md, docs/improvement.md | 운영 명령과 복구 이력은 운영 안내에 유지한다. 개선 완료 시 이 문서에는 검증 날짜와 결과를 남긴다. |

### 서버 코드

| 패키지 | 파일 | 확인 사항과 조치 |
|---|---|---|
| 루트·config | KraftApplication.java, JpaConfig.java, AuthConfig.java | 기본 부트스트랩, 감사 시각, 메서드 권한, 암호 인코더를 구성한다. 비웹 기동 시에도 필요한 빈을 검증한다. |
| admin·service | AdminCommand.java, AccountService.java | 관리자 생성·복구와 공개 가입을 구분한다. 5~6절의 예외 분류와 입력 분리를 적용한다. |
| service | DuplicateEmailException.java, DuplicateNicknameException.java | 두 예외는 가입 폼의 필드별 오류에 대응한다. 동시 가입에서도 같은 계약을 유지한다. |
| config | SecurityConfig.java | 공개 경로를 열거하고 나머지는 기본 거부한다. 가입 API 와일드카드는 기능 추가 시 공개 범위를 재검토한다. |
| config/auth | AccountDetailsService.java, AccountPrincipal.java, LoginSuccessHandler.java | 이메일 정규화와 ID 기반 동등성을 유지한다. 로그인 후 해시 제거와 목적지 소진을 확인한다. |
| config/logging | CommitLog.java, SecurityEventLogger.java, SecurityLog.java | 커밋 후 변경 기록과 인증 이벤트를 분리한다. 롤백·실패 시 결과가 뒤섞이지 않는지 검사한다. |
| config/logging | RequestLogFilter.java, UserIdLogFilter.java | 외부 필터에서 요청 ID와 IP를 만들고 보안 체인에서 사용자 ID를 추가한다. 연속 요청 간 MDC 잔류를 검사한다. |
| config/ratelimit | RateLimitFilter.java, RateLimitProperties.java | POST 경로별 고정 창을 사용한다. 누락·0 이하 횟수와 시간 설정을 기동 시 거부하도록 검증한다. |
| domain·web | BaseEntity.java, KstFormatter.java | Instant 저장과 서울 시각 표시를 분리한다. UTC 날짜가 한국에서 다음 날이 되는 경계를 검사한다. |
| domain/user | Role.java, User.java, UserRepository.java | 역할별 팩터리와 주소 정규화를 유지한다. 닉네임 비교는 실제 DB 정렬 규칙과 대조한다. |
| domain/post·service | Post.java, PostRepository.java, PostSummary.java, PostService.java | 목록은 본문을 생략하고 상세는 작성자를 함께 읽는다. 댓글 등록의 공유 잠금과 수정 버전 검사를 함께 시험한다. |
| domain/comment·service | Comment.java, CommentRepository.java, CommentView.java, CommentService.java | 삭제된 행의 뷰에서 작성자와 본문을 제거한다. 전체 행 수와 활성 수의 사용처를 분리한다. |
| service·web/api | EmailVerificationService.java, SignupApiController.java | 코드 저장·발송·세션 인증을 연결한다. 5절의 실패 및 만료 전이를 검사한다. |
| web/api | PostApiController.java, CommentApiController.java | 인증 주체에서 작성자를 얻는다. 생성 201과 삭제 204를 유지하며 댓글 위치와 버전 정보를 추가한다. |
| web/api/dto | EmailCodeRequestDto.java, EmailVerifyRequestDto.java, NicknameRequestDto.java | 발송과 검증의 이메일 형식·길이 제약을 통일한다. 닉네임 공백 제거 후 중복을 확인한다. |
| web/api/dto | PostSaveRequestDto.java, PostUpdateRequestDto.java, PostResponseDto.java | 생성·수정의 공통 길이 규칙을 한 곳에서 관리하고 수정 전용 버전을 구분한다. |
| web/api/dto | CommentSaveRequestDto.java, CommentResponseDto.java | 댓글 1,000자 제한을 유지한다. 생성 응답 변경 시 기존 시각 문자열 소비 여부를 확인한다. |
| web/error | ApiError.java, ApiException.java, ApiExceptionHandler.java, NotFoundException.java | 상태·오류 코드·필드 목록을 분리한다. 충돌 응답과 미분류 오류 검증을 추가한다. |
| web/error | ErrorResponses.java, SecurityErrorHandler.java, PageExceptionHandler.java | API와 화면의 401·403·404 처리 방식을 구분한다. 필터와 MVC 오류 JSON을 통일한다. |
| web/page | AccountController.java, SignupForm.java | 가입 시 세션 주소와 비밀번호 확인을 재검사한다. 폼 문자열에서 암호를 제외하는 처리를 유지한다. |
| web/page | AdminPostController.java, CurrentUserAdvice.java, IndexController.java | 편집 모델, 화면상 권한 표시, 페이지 조회를 담당한다. UI 노출과 실제 접근 권한을 각각 검사한다. |
| web/validation | MaxCodePoints.java, MaxUtf8Bytes.java | 두 검증기는 null을 허용하므로 필수 필드의 NotBlank를 유지한다. ASCII·한글·이모지 혼합값을 추가한다. |

### 설정, DB와 화면

| 파일 | 확인 사항과 조치 |
|---|---|
| application.yaml, application-local.yaml, application-prod.yaml, application-admin.yaml | 공통 JPA 스키마 검증과 메일 타임아웃을 유지한다. 로컬·운영·비웹 조합은 6절에 따라 검사한다. |
| logback-spring.xml | 서버와 관리자 파일, 접근·보안 로그의 분리와 보존 한도를 확인했다. 용량 상한으로 보존 기간이 짧아지는지 관찰한다. |
| db/migration/V1__create_users.sql, V5__unique_username.sql | 생성 열로 관리자 한 명을 보장한다. 이메일과 닉네임의 유일 제약 적용 시점이 다르므로 기존 데이터도 시험한다. |
| db/migration/V2__create_posts.sql, V3__create_comments.sql, V4__add_comment_deleted_at.sql | 작성자 참조, 글 삭제 시 연쇄 삭제, 댓글 삭제 시각을 구분한다. 새 버전 열은 후속 마이그레이션으로 추가한다. |
| static/js/app.js, static/css/app.css | 비동기 제출과 오류 표시, 줄바꿈과 초점 스타일을 확인했다. 3~5절의 브라우저 시나리오와 밝은·어두운 테마를 확인한다. |
| templates/fragments/layout.html, templates/login.html, templates/signup.html | CSRF 메타, 로그아웃 POST, 로그인 오류와 가입 상태 안내를 유지한다. 입력별 도움말과 오류 문구를 연결한다. |
| templates/index.html, templates/post.html, templates/admin/post-form.html | 목록·상세·편집 화면의 페이지 링크와 권한별 도구를 검증한다. 삭제 확인 문구에는 활성 댓글 수와 삭제 표시 행의 차이를 명확히 한다. |
| templates/error/403.html, 404.html, 429.html, 500.html | 오류별 문구는 분리되어 있다. 공통 CSS와 홈 링크는 루트 절대 경로이므로 하위 경로 배포 시 컨텍스트 경로를 반영한다. |
