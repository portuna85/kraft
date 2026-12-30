# Kraft 개인 블로그 개발 및 개선 작업 계획서

작성일 2026-12-27 · 분석 기준은 작업 시작 시점의 로컬 프로젝트

## 1. 목표와 정책

블로그 소유자 한 명이 관리자(ADMIN)로 글을 발행한다. 일반 사용자(GUEST)는 글을 읽고 댓글만 작성할 수 있다. OAuth 관련 구현과 설정은 전부 제거한다. 소셜 로그인 제공자 추가나 복구는 개발 범위에서 제외한다.

다음은 요구사항에서 정하지 않은 부분에 대해 확정해 구현한 1차 출시 정책이다.

- 글과 댓글은 비로그인 방문자도 읽을 수 있다. 댓글 작성에는 이메일·비밀번호로 로그인한 계정이 필요하다. 기존 GUEST는 로그인한 일반 회원을 뜻한다.
- 관리자는 글을 수정·삭제하고 댓글에 답하거나 댓글을 수정·삭제할 수 있다. 답글은 같은 목록에 일반 댓글로 등록한다.
- 일반 회원은 댓글을 등록하고 본인 댓글을 수정·삭제할 수 있다. 삭제한 댓글은 "삭제된 댓글입니다."로만 표시하고 댓글 수에는 넣지 않는다.
- 저장한 글은 즉시 발행한다. 초안, 예약 발행, 대댓글, 첨부 파일, 검색, 태그는 후속 과제로 둔다.

| 기능 | 비로그인 | GUEST | ADMIN |
|---|---|---|---|
| 공개 글 목록·상세와 댓글 조회 | 허용 | 허용 | 허용 |
| 글 작성·편집 화면 접근 | 차단 | 차단 | 허용 |
| 글 등록·수정·삭제 | 차단 | 차단 | 허용 |
| 댓글 등록 | 로그인 필요 | 허용 | 허용 |
| 댓글 수정 | 차단 | 본인만 | 허용 |
| 댓글 삭제 | 차단 | 본인만 | 허용 |
| 웹에서 역할 변경 | 미제공 | 미제공 | 미제공 |

## 2. 작업 전 상태와 재현 결과 (2026-12-27 작업 전 기록)

아래 2장은 구현을 시작하기 전의 기록이다. 지금의 상태가 아니다. 구현 상황은 6장을 본다.

메인 Java 24개, 리소스 설정 1개, 테스트 1개와 루트 빌드·IDE 파일을 검토했다. 기존 docs, templates, static 디렉터리는 비어 있었다. 현재 폴더에 Git 메타데이터가 없어 변경 이력과 과거 배포 상태는 판단하지 않았다.

| 확인 항목 | 관찰 결과 | 영향 |
|---|---|---|
| 실행 환경 | Temurin 25.0.5, Gradle Wrapper 9.9.4, Spring Boot 4.2.1, spring-security-config 7.2.1 | 현재 빌드 기준으로 보안 설정을 재작성한다. |
| `.\gradlew.bat test --offline --console=plain` | compileJava에서 오류 24건으로 중단 | 테스트 실행 전 실패했다. 오류 수에는 연쇄 오류가 포함된다. |
| 인증 코드 | 다른 프로젝트 패키지 참조, OAuth 클라이언트 클래스 및 javax.servlet 누락, WebSecurityConfigurerAdapter 해석 실패 | 사용하지 않을 인증 경로를 삭제하고 폼 로그인을 구성한다. |
| 추가 정적 진단 | Role.USER 부재, User에 없는 메서드 호출, 엔티티 관계 매핑 누락, DB 연결 정보 부재 | 컴파일 복구 후 JPA 기동과 실제 요청을 별도로 검증한다. |
| 기능 구현 | 게시글·댓글 처리와 화면 대부분이 비어 있음 | 기존 기능의 권한 변경과 신규 기능 개발을 구분해 작업한다. |

### 2.1 빌드·설정·도구 파일

| 파일 | 진단과 조치 |
|---|---|
| build.gradle | Web MVC, Thymeleaf, JPA, Security, Lombok, MariaDB 드라이버 구성. OAuth 클라이언트 의존성은 없다. 입력 검증, 보안 테스트, 마이그레이션 도구와 MariaDB 지원 모듈, MariaDB 통합 테스트 의존성을 단계별로 추가한다. |
| settings.gradle | 프로젝트명 kraft 유지. 단일 모듈로 충분하다. |
| gradlew, gradlew.bat | 각각 Unix와 Windows에서 Wrapper JAR을 실행한다. 로컬과 CI에서 같은 Wrapper를 사용한다. |
| gradle/wrapper/gradle-wrapper.properties, gradle-wrapper.jar | 배포 버전과 실행 진입점을 확인했다. 바이너리 내부 코드는 분석 대상에서 제외한다. |
| .gitattributes, .gitignore | 실행 스크립트 줄바꿈과 JAR 바이너리 처리, IDE·빌드 결과 제외 규칙을 유지한다. 로컬 비밀 설정과 .env 제외 규칙을 추가한다. |
| kraft.iml, .idea/{misc.xml,compiler.xml,gradle.xml} | IDE 모듈, Java 25, Lombok 처리와 Gradle 연결 설정이다. 빌드 기준은 build.gradle로 유지한다. |
| .idea/{AndroidProjectSystem.xml,workspace.xml,.gitignore} | 개발 도구 및 개인 작업 상태 파일이다. 서비스 설정을 넣지 않는다. |
| .gradle/, build/ | 체크섬·실행 이력·잠금 파일과 생성 결과물이다. 목록과 용도만 확인하고 직접 수정하지 않는다. |
| src/main/resources/application.yaml | 애플리케이션 이름만 있다. DB 접속값은 환경변수로 주입하고 운영 스키마는 마이그레이션 후 validate로 검증한다. |
| src/test/java/com/kraft/KraftApplicationTests.java | contextLoads 한 건만 있다. 별도 테스트 DB에서 컨텍스트 기동을 확인하고 권한·영속성 테스트를 추가한다. |

### 2.2 메인 Java 파일별 작업

경로 기준은 `src/main/java/com/kraft/`이다.

| 파일 | 현재 상태와 계획 |
|---|---|
| KraftApplication.java | 루트 패키지에서 애플리케이션을 시작한다. 신규 구성 요소도 하위 패키지에 둔다. |
| config/JpaConfig.java | JPA Auditing 활성화를 유지하고 생성·수정 시각 기록을 검증한다. |
| config/WebConfig.java | 로그인 인자 리졸버 등록만 담당한다. 리졸버와 함께 제거한다. |
| config/auth/CustomOAuth2UserService.java | 외부 패키지 import, 구형 서블릿 참조, User에 없는 update·getRoleKey 호출이 있다. 파일 전체를 삭제한다. |
| config/auth/dto/OAuthAttributes.java | Google·Naver 속성 변환과 현재 User에 없는 빌더를 사용한다. 파일 전체를 삭제한다. |
| config/auth/dto/SessionUser.java | username·email이 User 타입이고 생성자가 값을 채우지 않는다. 삭제하고 인증 주체에서 사용자 ID를 얻는다. |
| config/auth/LoginUser.java | 현재 컨트롤러에서 사용하지 않는 인자 애너테이션이다. 삭제한다. |
| config/auth/LoginUserArgumentResolver.java | 세션의 user 속성에 의존한다. 삭제하고 Spring Security의 인증 주체를 사용한다. |
| config/auth/SecurityConfig.java | 구형 어댑터, 없는 Role.USER, API 전체 단일 규칙, CSRF·프레임 보호 해제, 소셜 로그인 연결을 제거한다. 요청별 SecurityFilterChain으로 교체한다. |
| domain/BaseEntity.java | createdAt·modifiedAt 공통 매핑을 유지한다. 저장 시각은 UTC로 통일하고 화면에서 한국 시각으로 변환한다. |
| domain/user/Role.java | ADMIN과 GUEST, ROLE_ADMIN과 ROLE_GUEST 매핑을 유지한다. |
| domain/user/User.java | 이메일·비밀번호 로그인 주석과 기본 필드가 있다. 단일 Post 참조를 제거하고 역할, 해시 비밀번호, 이메일 유일성 제약을 추가한다. |
| domain/user/UserRepository.java | findByEmail을 인증 조회에 사용한다. 가입과 조회에 같은 이메일 정규화 규칙을 적용한다. |
| domain/post/Post.java | int ID를 Long으로 통일하고 author를 필수 다대일로 매핑한다. 생성·수정 시 제목과 본문만 변경받는다. |
| domain/post/PostRepository.java | findAllDesc의 전체 조회를 페이지 조회로 전환한다. 목록은 본문 없이 제목·작성자 닉네임·일시만 조회한다. |
| domain/comment/Comment.java | 빈 클래스다. 글·작성자·내용·시각을 가진 엔티티로 구현한다. |
| service/PostService.java | 빈 클래스다. 공개 조회와 관리자 전용 변경 메서드를 분리하고 트랜잭션을 적용한다. |
| web/IndexController.java | 컨트롤러 선언만 있다. 홈 목록과 상세 화면을 연결하고 관리 화면은 별도 컨트롤러로 분리한다. |
| web/api/PostApiController.java | 빈 클래스다. 관리자 글 등록·수정·삭제 요청을 처리한다. |
| web/api/UserApiController.java | 빈 클래스다. 회원가입은 MVC 폼으로 처리하고 사용하지 않는 API 클래스는 제거한다. |
| web/api/dto/PostSaveRequestDto.java | 제목·본문 입력 검증을 구현한다. 작성자와 역할은 받지 않는다. |
| web/api/dto/PostUpdateDto.java | PostUpdateRequestDto로 변경하고 수정 가능한 필드만 선언한다. |
| web/api/dto/PostResposeDto.java | 오타를 PostResponseDto로 고친다. 상세 화면에 필요한 값만 반환한다. |
| web/api/dto/PostsListResponseDto.java | Getter만 있는 빈 클래스다. 목록 한 건의 요약을 담는 PostSummaryDto로 정리한다. |

## 3. 인증 전환과 관리자 운영

### 3.1 OAuth 완전 제거

1. SecurityConfig에서 CustomOAuth2UserService 주입과 oauth2Login 호출을 함께 제거한다. 인증 설정을 바꾸는 동안 모든 요청을 임시로 허용하지 않는다.
2. CustomOAuth2UserService, OAuthAttributes를 삭제한다. 기존 인증 흐름 전용으로 쓰이던 SessionUser, LoginUser, LoginUserArgumentResolver, WebConfig도 함께 정리한다.
3. 소스·테스트·빌드·리소스에서 제공자 이름, 로그인 링크, 콜백 경로, 클라이언트 키, 관련 import와 설정 잔여물을 검색한다. 현재 application.yaml에는 제공자 설정이 없다. 외부 배포 환경에 기존 키가 있다면 사용처를 확인한 뒤 폐기한다.
4. 기존 운영 DB가 있다면 비밀번호가 없는 계정 수를 먼저 확인한다. 본인 확인 후 비밀번호를 설정하기 전까지 해당 계정 로그인을 막는다. 공통 임시 비밀번호를 발급하거나 이메일 일치만으로 계정을 연결하지 않는다. 전환 배포 시 기존 로그인 세션은 만료시킨다.

### 3.2 일반 회원과 관리자 생성

- 회원가입 폼은 이메일, 닉네임, 비밀번호(재입력 포함)만 받는다. 이메일은 앞뒤 공백 제거와 소문자 변환 후 저장한다. 이메일과 닉네임 중복은 DB 유일 제약으로도 차단한다.
- 가입하려면 이메일 인증번호를 확인해야 한다(5분 유효, 5회 시도, 60초 뒤 재발송). 인증한 브라우저 세션에서만 그 이메일로 가입할 수 있다. 인증번호는 해시로 메모리에만 보관한다.
- 일반 회원 생성 메서드에서 GUEST를 지정한다. role, authorId 등 허용하지 않은 필드를 요청에 넣어도 계정 권한과 작성자에 영향을 줄 수 없어야 한다.
- 비밀번호는 [Spring Security PasswordEncoder](https://docs.spring.io/spring-security/reference/servlet/authentication/passwords/password-encoder.html)로 단방향 변환한다. 원문과 해시는 응답·세션 표시 정보·로그에 노출하지 않는다.
- 블로그 소유자는 공개 가입을 열기 전에 운영 전용 일회성 명령으로 생성한다. 이메일과 초기 비밀번호는 보호된 입력으로 전달한다. 기존 관리자 또는 동일 이메일 계정이 있으면 자동 승격하지 않고 중단한다. 동시 실행을 막고 완료 후 ADMIN 한 명을 확인한다.
- 관리자 복구는 운영자가 본인 확인 후 기존 계정의 비밀번호를 재설정하고 세션을 만료시키는 절차로 제한한다. 첫 가입자 자동 승격, 공개 권한 변경 API, 소스에 고정된 관리자 비밀번호는 사용하지 않는다.

### 3.3 요청 및 서비스 권한

- [폼 로그인](https://docs.spring.io/spring-security/reference/servlet/authentication/passwords/form.html)에 email 파라미터를 지정한다. UserDetailsService가 계정을 조회하고 Role.key를 권한으로 제공한다. 로그인 실패 시 계정 존재 여부를 구분하지 않는 안내를 표시한다.
- [요청 인가 규칙](https://docs.spring.io/spring-security/reference/servlet/authorization/authorize-http-requests.html)은 HTTP 메서드와 경로를 함께 지정한다. 공개 조회, 인증 처리, 댓글, 관리자 경로를 명시한 뒤 나머지는 denyAll로 닫는다. 오류 렌더링의 내부 ERROR 디스패치도 테스트한다.
- [메서드 보안](https://docs.spring.io/spring-security/reference/servlet/authorization/method-security.html)을 활성화하고 게시글 변경에 `@PreAuthorize("hasRole('ADMIN')")`을 적용한다. 댓글 수정·삭제는 작성자 본인인지 서비스에서 확인하고 ADMIN은 모두 허용한다. 댓글 등록은 ADMIN과 GUEST만 허용한다. 작성자는 인증된 사용자 ID로 서버에서 조회한다.
- [CSRF 보호](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)를 유지한다. 폼에는 토큰을 포함하고 JSON 요청은 토큰을 헤더로 보낸다. 로그아웃은 POST로만 처리한다. 기존 H2 콘솔과 /profile 공개 예외는 제거한다.
- 운영에서는 HTTPS와 Secure·HttpOnly·SameSite 세션 쿠키를 적용한다. 로그인·회원가입·댓글 등록에 요청 빈도 제한을 두고 차단 횟수를 기록한다.

## 4. 데이터 구조와 일관성

| 테이블 | 주요 열과 제약 | 조회 기준 |
|---|---|---|
| users | id BIGINT PK, email UNIQUE NOT NULL, username UNIQUE, password_hash, role 문자열 필수 | 이메일 단건 조회 |
| posts | id BIGINT PK, author_id FK 필수, title VARCHAR(100), content TEXT 필수 | id 내림차순, 기본 10건 |
| comments | id BIGINT PK, post_id·author_id FK 필수, content VARCHAR(1000) 필수 | (post_id, id) 인덱스, 오래된 순 20건 |

- 세 테이블에 생성·수정 시각을 기록한다. 역할은 EnumType.STRING으로 저장한다. 모든 ID는 Java Long으로 맞춘다.
- Post → User, Comment → User, Comment → Post는 지연 로딩 다대일 관계로 둔다. 목록 조회는 DTO 프로젝션으로 작성자별 추가 쿼리를 방지한다. 사용자 삭제가 게시글 삭제로 전파되지 않게 한다.
- 제목은 공백 제외 유효 내용이 있어야 하며 최대 100자, 본문은 필수이며 UTF-8 기준 60,000바이트 이내, 댓글은 공백만으로 등록할 수 없고 최대 1,000자로 제안한다. 한글·이모지 경계값을 검증한다.
- 첫 버전은 글 삭제 시 연결된 댓글도 함께 삭제한다. 관리자에게 삭제될 댓글 수와 복구 제한을 안내하고 확인받는다. DB의 댓글 post_id에 ON DELETE CASCADE를 적용하고 글 삭제와 댓글 작성이 겹쳐도 고아 댓글이 남지 않는지 검증한다.
- 신규 DB는 Flyway로 users → posts → comments 순서로 생성한다. 기존 DB는 백업 후 실제 테이블명, 이메일 중복, 누락된 작성자, ID 범위, 기존 비밀번호 형식을 먼저 조사한다. 복제본에서 데이터 보정과 외래 키 적용 후 행 수를 대조한다. 확인되지 않은 기존 계정에 관리자 역할을 부여하지 않는다.

## 5. 화면과 요청 계약

Thymeleaf는 읽기 화면과 입력 폼을 렌더링한다. 게시글·댓글 변경은 같은 출처의 JSON API로 통일한다. 화면과 API가 같은 서비스에서 권한과 입력 규칙을 적용한다.

| 메서드 및 경로 | 허용 대상 | 성공 시 동작 |
|---|---|---|
| GET /, GET /posts/{id} | 모두 | 최신 글 목록, 글 상세와 댓글 페이지 표시 |
| GET /css/**, /js/**, /images/** | 모두 | 정적 파일 제공 |
| GET·POST /signup, /login | 비로그인 | 폼 표시, 가입 후 로그인 화면 이동, 로그인 후 원래 화면 복귀 |
| POST /api/v1/signup/email-code | 비로그인 | 인증번호 메일 발송, 204 |
| POST /api/v1/signup/email-verification | 비로그인 | 인증번호 확인, 204 |
| POST /api/v1/signup/nickname-check | 비로그인 | 200과 사용 가능 여부 반환 |
| POST /logout | 로그인 회원 | 세션 무효화 후 홈 이동 |
| GET /admin/posts/new, /admin/posts/{id}/edit | ADMIN | 작성·수정 폼 표시 |
| POST /api/v1/posts | ADMIN | 201과 신규 글 ID 반환 |
| PUT /api/v1/posts/{id} | ADMIN | 200과 변경된 글 반환 |
| DELETE /api/v1/posts/{id} | ADMIN | 204 후 목록으로 이동 |
| POST /api/v1/posts/{postId}/comments | GUEST, ADMIN | 201과 댓글 표시 정보 반환 |
| PUT /api/v1/posts/{postId}/comments/{commentId} | 작성자, ADMIN | 소속 확인 후 수정, 200 |
| DELETE /api/v1/posts/{postId}/comments/{commentId} | 작성자, ADMIN | 소속 확인 후 삭제 표시, 204 |

- 비로그인 상태에서 보호된 화면을 열면 로그인으로 이동한다. API는 유효한 CSRF 토큰이 있을 때 미인증 401, 권한 부족 403을 반환한다. 토큰 누락·불일치는 별도로 403을 검증한다.
- 입력 오류 400, 리소스 부재 및 글·댓글 경로 불일치 404, 중복 가입 409, 요청 제한 초과 429로 구분한다. API는 오류 코드·안내문·필드 오류를 반환한다. 보안 필터에서 발생하는 401·403도 동일한 형식으로 처리한다.
- 홈에는 블로그명, 소개, 최신 글과 페이지 이동을 배치한다. 상세에는 작성일, 본문, 댓글 목록과 로그인 안내 또는 댓글 입력 폼을 둔다. 관리 기능은 ADMIN에만 표시한다.
- 본문과 댓글은 일반 텍스트로 저장하고 Thymeleaf의 th:text와 CSS 줄바꿈 처리를 사용한다. 새 댓글도 textContent로 출력한다. 빈 목록, 입력 실패, 세션 만료, 삭제된 글, 모바일 화면과 키보드 탐색을 확인한다.

## 6. 단계별 작업 순서와 완료 조건

아래 체크박스는 구현 진행 상황을 기록하기 위한 것이다. 앞 단계의 완료 조건을 충족하면 다음 단계로 이동한다.

| 단계 | 작업 단위 | 완료 조건 |
|---|---|---|
| [x] 1. 빌드 복구 | 3.1의 인증 코드 삭제, SecurityFilterChain 교체, 불필요한 import 정리 | 잔여 참조 검색 결과 없음, compileJava 성공, 보호 경로 기본 차단 |
| [x] 2. 저장소 기동 | DB 프로필, 마이그레이션, 엔티티 관계와 ID 수정, CommentRepository 추가 | 빈 MariaDB에서 기동 및 재기동 성공, contextLoads 통과 |
| [x] 3. 계정과 권한 | 가입·로그인·로그아웃, 관리자 초기화, 메서드 보안 적용 | 관리자 1명과 일반 회원으로 로그인 가능, 중복 초기화·권한 주입 차단 |
| [x] 4. 게시글 | DTO와 PostService, API, 목록·상세·관리 화면 구현 | 관리자가 작성한 글을 방문자가 읽고 일반 회원의 직접 변경 요청은 모두 실패 |
| [x] 5. 댓글 | CommentService, CommentApiController, 댓글 입력·조회·관리자 삭제 구현 | 로그인 회원만 등록 가능, 소속 검증과 삭제 일관성 테스트 통과 |
| [x] 6. 출시 점검 | 예외 처리, 요청 제한, 모바일·접근성, 운영 설정, 백업 복구 훈련 | 아래 인수 테스트와 clean build 통과, 복구 절차 확인 |

### 검증 명령

프로젝트 루트의 PowerShell에서 실행한다. 의존성 추가 후에는 온라인으로 해석할 수 있는 환경을 사용한다. 통합 테스트는 운영 DB와 분리된 MariaDB에서 실행한다.

```powershell
# 1단계 이후 아래 검색은 일치 항목이 없어야 한다. 계획서와 빌드 산출물은 제외한다.
rg -ni 'oauth|google|naver|jojoldu|javax\.servlet|SessionUser|LoginUser|WebSecurityConfigurerAdapter|Role\.USER' src build.gradle settings.gradle
.\gradlew.bat compileJava
.\gradlew.bat test
.\gradlew.bat clean build
```

### 인수 테스트

| ID | 시나리오 | 통과 기준 |
|---|---|---|
| A01 | 가입 요청에 ADMIN 역할을 추가하고 동일 이메일로 재가입 | 권한 상승 없음, 중복 계정 없음 |
| A02 | 관리자 초기화 2회 실행, 기존 일반 회원 이메일로 초기화 시도 | 관리자 수는 1명, 기존 계정 역할 불변 |
| A03 | 로그인 실패·성공·로그아웃 후 이전 세션으로 재요청 | 실패 정보 최소화, 로그아웃 이후 변경 차단 |
| P01 | 비로그인·GUEST·ADMIN으로 글 목록과 상세 접근 | 모두 조회 가능, 관리자에게만 편집 도구 노출 |
| P02 | 유효한 CSRF 토큰으로 일반 회원이 POST·PUT·DELETE 직접 호출 | 각각 403, 글 수·내용·수정 시각 불변 |
| P03 | 일반 회원으로 보안 프록시를 거쳐 PostService 변경 메서드 직접 호출 | 접근 거부, DB 변경 없음 |
| P04 | 관리자가 글 등록·수정·삭제, 작성자 ID 위조 시도 | 정상 요청 201·200·204, 작성자 바꿔치기 불가 |
| C01 | 방문자·일반 회원·관리자가 같은 글에 댓글 등록 | 유효한 토큰 기준 각각 401·201·201, 작성자 일치 |
| C02 | 일반 회원이 타인 댓글 수정·삭제 시도, 관리자가 다른 글 ID로 삭제 시도 | 각각 403·404, 댓글 보존. 본인 댓글은 수정·삭제 가능 |
| C03 | 없는 글에 댓글 등록, 댓글이 있는 글 삭제, 삭제와 등록 동시 실행 | 없는 글은 404, 삭제된 글의 댓글 0건 |
| S01 | 관리자 글 등록·일반 회원 댓글 요청에 CSRF 토큰 생략 | 모두 403, 저장 없음 |
| S02 | 스크립트 형태의 댓글, 빈 입력, 길이 경계값과 초과값 제출 | 스크립트는 문자로 출력, 유효 입력만 저장 |
| D01 | 목록 2페이지 이상 조회, 애플리케이션 재시작 | 정렬과 페이지 경계 일치, 작성자별 추가 쿼리 없음, 데이터 유지 |

권한 테스트는 MockMvc에 실제 보안 필터를 연결한다. 잘못된 토큰 때문에 발생한 403을 역할 검사 성공으로 오인하지 않도록 정상 토큰과 관리자 성공 사례를 대조한다. 저장소 테스트에서는 실제 외래 키와 유일 제약 위반도 검증한다.

## 7. 배포 및 후속 개선

- **배포 전** 운영 DB 백업과 복원 테스트를 완료한다. 기존 데이터가 있으면 마이그레이션 전후 사용자·글·댓글 건수와 관리자 수를 기록한다. 비밀값, 테스트 계정, 개발용 콘솔 노출 여부를 점검한다.
- **배포 직후** 방문자 조회 → 일반 회원 댓글 등록 → 일반 회원 글 작성 거부 → 관리자 글 작성·삭제 순서로 확인한다. 인증 실패 급증, 5xx, DB 오류를 모니터링한다. 로그에는 작업자 ID·대상 ID·결과만 기록하고 비밀번호·세션 토큰·댓글 원문은 제외한다.
- **중단과 복구** 권한 우회나 데이터 손실이 확인되면 쓰기를 중단한다. 이전 버전과 DB 호환성을 확인하고 호환될 때만 이전 빌드로 복귀한다. 복원이 필요하면 배포 후 신규 데이터를 별도 보존하고 백업 복제본에서 검증한 뒤 전환한다. 최초 배포라면 검증이 끝날 때까지 공개를 보류한다.
- **후속 개선** 가입 이메일 인증은 1차 출시에 포함했다. 다음 후보는 회원 비밀번호 재설정(기존 인증번호 재사용), CI, 댓글 신고 순이며 운영 초기의 댓글 스팸과 가입 실패를 보고 조정한다. 글이 늘면 검색, 태그, RSS, 사이트맵을 추가한다. 초안 도입 시 목록·상세·검색·댓글 등록 모두에 공개 상태 검사를 추가한다.

