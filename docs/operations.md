# Kraft 운영 안내

## 로컬 실행 (PowerShell)

```powershell
docker compose up -d --wait db mail
.\gradlew.bat bootRun --args='--spring.profiles.active=local'
```

`compose.yaml`의 비밀번호는 로컬 개발 전용이다. 테스트(`.\gradlew.bat test`)는 별도의 일회용 MariaDB 컨테이너를 사용하므로 Docker가 실행 중이어야 한다.

## 환경변수 (운영)

- `KRAFT_DB_URL` (예: `jdbc:mariadb://<호스트>:3306/kraft`), `KRAFT_DB_USERNAME`, `KRAFT_DB_PASSWORD`
- `SPRING_PROFILES_ACTIVE=prod`: Secure 세션 쿠키와 프록시 헤더 처리를 켠다.

- 메일(SMTP): `KRAFT_MAIL_HOST`, `KRAFT_MAIL_PORT`(기본 587), `KRAFT_MAIL_USERNAME`, `KRAFT_MAIL_PASSWORD`, `KRAFT_MAIL_FROM`(기본 사용자명). `prod`는 STARTTLS와 인증을 요구한다.

값은 저장소에 커밋하지 않는다.

프로필을 지정하지 않으면 `local`로 실행된다. 운영에서 `SPRING_PROFILES_ACTIVE=prod`를 빠뜨리면 로컬 개발용 DB 설정으로 접속하려 한다.

## HTTPS

앱 앞의 리버스 프록시에서 TLS를 종료하고 HTTP는 HTTPS로 넘긴다. 프록시는 `X-Forwarded-For`, `X-Forwarded-Proto`를 **덮어써서** 전달해야 하며, 앱 포트는 외부에 열지 않는다. 그렇지 않으면 요청 제한이 우회되거나 모든 방문자가 한 주소로 묶인다.

## 관리자 생성과 복구

공개 가입을 열기 전에 실행한다. 비밀번호는 명령줄 인자로 넘기지 않는다.

```powershell
$env:KRAFT_ADMIN_EMAIL = Read-Host '관리자 이메일'
$secure = Read-Host '비밀번호(8자 이상)' -AsSecureString
$env:KRAFT_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $secure).Password
.\gradlew.bat bootRun --args='--spring.profiles.active=prod,admin'
Remove-Item Env:KRAFT_ADMIN_PASSWORD, Env:KRAFT_ADMIN_EMAIL
```

- 로컬 DB에는 `prod` 대신 `local`을 쓴다. `KRAFT_ADMIN_NICKNAME`으로 닉네임을 바꿀 수 있다(기본 `관리자`).
- 관리자가 이미 있거나 같은 이메일의 계정이 있으면 승격하지 않고 중단한다.
- 비밀번호 재설정: 본인 확인 후 `$env:KRAFT_ADMIN_ACTION = 'reset-password'`를 더해 실행하고, **앱을 재시작**해 기존 세션을 만료시킨다.

## 회원 가입

이메일 인증번호(5분 유효, 5회 시도, 60초 뒤 재발송), 닉네임 중복 확인, 비밀번호 재입력을 거친다. 로컬에서는 메일이 밖으로 나가지 않으며 <http://localhost:8025>(Mailpit)에서 확인한다. 인증번호는 메모리에만 있어 재시작하면 다시 받아야 한다.

## 로그

기본 위치는 실행 폴더의 `logs/`이고 `KRAFT_LOG_DIR`로 바꾼다.

- `kraft.log`: 애플리케이션 INFO 이상 (access·security 제외)
- `kraft-error.log`: WARN 이상과 예외 스택
- `kraft-access.log`: 요청별 메서드, 경로, 상태, 처리시간(ms), IP
- `kraft-security.log`: 로그인·로그아웃·가입, 인증·권한 거부, CSRF 실패, `요청 제한 차단`
- `kraft-admin.log`: `admin` 프로필 일회성 명령

날짜 또는 50MB 단위로 `kraft*-yyyy-MM-dd.N.log.gz`에 압축한다. security·admin은 90일, 나머지는 30일 보관하고 종류별 1GB를 넘으면 오래된 것부터 지운다.

응답 헤더 `X-Request-Id` 값을 `req=`로 검색하면 한 요청의 기록을 모을 수 있다.

```powershell
Get-Content logs\kraft-error.log -Encoding UTF8 -Tail 50 -Wait
```

access·security 파일에는 IP(개인정보)가 있으므로 접근을 제한한다.

## 백업과 복원

```bash
mariadb-dump --single-transaction --default-character-set=utf8mb4 -u <user> -p kraft > kraft.sql
mariadb --default-character-set=utf8mb4 -u <user> -p kraft_restore < kraft.sql
```

복원 DB에서 사용자·글·댓글·관리자 수를 원본과 대조한 뒤 전환한다. PowerShell의 `>`는 인코딩을 바꿀 수 있으므로 bash나 `--result-file` 옵션을 쓴다. 덤프에는 개인정보가 있으니 접근을 제한한다.

### 복원 훈련 기록

| 일자 | 원본 → 복원 대상 | 사용자 | 글 | 댓글 | 관리자 | 결과 |
|---|---|---|---|---|---|---|
| 2026-12-30 | 로컬 개발 DB → 일회용 컨테이너의 `kraft_restore` | 2 → 2 | 1 → 1 | 2 → 2 | 1 → 1 | 일치 (`CHECKSUM TABLE`도 일치) |

운영 DB로는 아직 훈련하지 않았다. 첫 배포 전에 다시 수행한다.

## 배포 전후 점검

- 배포 전: 백업과 복원 확인, 비밀값·테스트 계정·개발 콘솔 노출 점검.
- 이전에 소셜 로그인 키를 배포 환경에 넣은 적이 있다면 사용처를 확인하고 제공자 콘솔에서 폐기한다.
- 배포 직후: 방문자 조회 → 회원 댓글 등록 → 회원 글 작성 거부 → 관리자 글 작성·삭제.
- 로그의 `요청 제한 차단`, 로그인 실패 급증, 5xx, DB 오류를 지켜본다.
- 권한 우회나 데이터 손실이 확인되면 쓰기를 중단하고, DB 호환성을 확인한 뒤 이전 빌드로 돌아간다.

## 알려진 제한

- 요청 제한은 메모리에만 있다(서버 1대 기준, 재시작 시 초기화).
- 세션도 메모리에 있어 재시작하면 모두 로그아웃된다.
