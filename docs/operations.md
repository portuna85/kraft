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

`prod`는 DB 주소·계정·암호가, 웹 서버는 여기에 SMTP 호스트·계정·암호·발신자가 없으면 시작하지 않는다(오류에는 빠진 키만 표시). `local`과 함께 지정해도 시작하지 않는다. 배포 스크립트에서 `prod` 선택을 확인한다.

- 메일(SMTP): `KRAFT_MAIL_HOST`, `KRAFT_MAIL_PORT`(기본 587), `KRAFT_MAIL_USERNAME`, `KRAFT_MAIL_PASSWORD`, `KRAFT_MAIL_FROM`(기본 사용자명). `prod`는 STARTTLS와 인증을 요구한다.

값은 저장소에 커밋하지 않는다.

프로필을 지정하지 않으면 `local`로 실행된다. 운영에서 `SPRING_PROFILES_ACTIVE=prod`를 빠뜨리면 로컬 개발용 DB 설정으로 접속하려 한다.

## HTTPS

앱 앞의 리버스 프록시에서 TLS를 종료하고 HTTP는 HTTPS로 넘긴다. 프록시는 `X-Forwarded-For`, `X-Forwarded-Proto`를 **덮어써서** 전달해야 하며, 앱 포트는 외부에 열지 않는다. 그렇지 않으면 요청 제한이 우회되거나 모든 방문자가 한 주소로 묶인다.

## 배포 (리눅스 서버 1대, Docker Compose)

`compose.prod.yaml`은 Caddy(HTTPS), 앱, MariaDB 11.8을 실행한다. 요청 제한·세션·인증번호가 메모리에 있으므로 앱은 1개만 띄운다. 메일은 외부 SMTP(STARTTLS, 보통 587 포트)를 쓴다.

준비: 도메인의 A/AAAA 레코드를 서버로 연결하고, 방화벽에서 80·443(과 SSH)만 연다.

```bash
git clone https://github.com/portuna85/kraft.git && cd kraft
cp deploy/prod.env.example prod.env && chmod 600 prod.env   # 값을 채운다
docker compose --env-file prod.env -f compose.prod.yaml up -d --build --wait
```

관리자 생성은 앱을 띄운 뒤 실행한다. 비밀번호는 셸 기록에 남지 않게 입력받는다. 재설정은 `KRAFT_ADMIN_ACTION=reset-password`로 하고, 끝나면 앱을 `restart app` 한다.

```bash
read -rp '관리자 이메일: ' KRAFT_ADMIN_EMAIL
read -rsp '비밀번호(8자 이상): ' KRAFT_ADMIN_PASSWORD; echo
export KRAFT_ADMIN_EMAIL KRAFT_ADMIN_PASSWORD
docker compose --env-file prod.env -f compose.prod.yaml run --rm --no-deps \
  -e SPRING_PROFILES_ACTIVE=prod,admin -e KRAFT_ADMIN_ACTION=create \
  -e KRAFT_ADMIN_EMAIL -e KRAFT_ADMIN_PASSWORD app
echo "종료 코드: $?"
unset KRAFT_ADMIN_EMAIL KRAFT_ADMIN_PASSWORD
```

- 업데이트: `git pull` 후 위의 `up -d --build --wait`를 다시 실행한다. 실행 전에 백업한다. 재시작하면 모두 로그아웃된다.
- 로그: 앱 로그 파일은 `logs` 볼륨에 있다. `docker compose --env-file prod.env -f compose.prod.yaml exec app tail -n 50 /app/logs/kraft-error.log`
- `down -v`는 DB와 인증서 볼륨까지 지운다. 운영에서는 쓰지 않는다.
- 첫 배포 후 `kraft-access.log`의 `ip=`가 실제 방문자 주소인지 확인한다. 모두 `172.x`이면 요청 제한이 방문자 전체에 함께 걸린다.

### 매일 백업

`sh deploy/backup.sh`는 `backups/`에 압축 덤프를 만들고 14일이 지난 것을 지운다. cron 예시(경로는 실제 위치로 바꾼다):

```
30 4 * * * cd /srv/kraft && sh deploy/backup.sh >> backups/backup.log 2>&1
```

처음 한 번은 `mkdir -m 700 backups`를 해 둔다. **덤프를 서버 밖에도 복사한다.** 복사 수단은 아직 정하지 않았다. `prod.env`도 따로 안전한 곳에 보관한다.

### 로컬 리허설

`prod.env`에 `KRAFT_DOMAIN=localhost`, `KRAFT_MAIL_HOST=mail`, `KRAFT_MAIL_PORT=1025`와 임의의 값을 넣고 실행한다. 80·443 포트가 비어 있어야 한다. 메일은 <http://localhost:8026>에서 확인한다. 인증서는 Caddy 자체 서명이라 브라우저가 경고한다.

```bash
docker compose -p kraft-rehearsal --env-file prod.env -f compose.prod.yaml -f deploy/compose.rehearsal.yaml up -d --build --wait
docker compose -p kraft-rehearsal --env-file prod.env -f compose.prod.yaml -f deploy/compose.rehearsal.yaml down -v
```

## V5(닉네임 유일 제약) 적용 전 점검

회원 데이터가 있고 V5가 아직 성공하지 않은 DB에만 해당한다. 빈 DB이거나 `flyway_schema_history`에 V5 성공 기록이 있으면 건너뛴다. V5는 중복 닉네임 뒤에 계정 번호를 붙이는데, 그 결과가 다른 회원의 이름과 같으면 배포가 중단된다. DB 복제본에서 아래 읽기 전용 쿼리를 실행한다. 결과가 0행이어야 한다.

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

- **미적용**: 쓰기를 멈추고 백업한다. 기존 이름은 유지하고 중복 회원에게만 30자 이내의 미사용 이름을 준다. 변경 전후 ID 대응표를 남기고 다시 점검한 뒤, 복제본에서 V5를 먼저 통과시킨다.
- **실패 이력 있음**: V5의 UPDATE는 이미 반영되어 있을 수 있다. 스키마 이력, 실제 인덱스, 원본 대비 이름 변경을 대조한다. 복제본에서 복구와 재적용을 검증한 뒤 운영에 반영한다. 이력만 지우거나 곧바로 다시 실행하지 않는다.
- **적용 성공**: V5 파일과 체크섬을 바꾸지 않는다. 추가 변경은 새 버전으로 만든다.

적용 후 회원 수, 회원 ID, 관리자 수, 글·댓글의 작성자 참조를 원본과 대조한다.

## 관리자 생성과 복구

공개 가입을 열기 전에 실행한다. 비밀번호는 명령줄 인자로 넘기지 않는다.

별도의 PowerShell 창에서 실행한다. 동작은 매번 명시한다.

```powershell
try {
    $env:KRAFT_ADMIN_ACTION = 'create'   # 비밀번호 재설정은 'reset-password'
    $env:KRAFT_ADMIN_EMAIL = Read-Host '관리자 이메일'
    $secure = Read-Host '비밀번호(8자 이상)' -AsSecureString
    $env:KRAFT_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $secure).Password
    .\gradlew.bat bootRun --args='--spring.profiles.active=prod,admin'
    "종료 코드: $LASTEXITCODE"
} finally {
    Remove-Item Env:KRAFT_ADMIN_ACTION, Env:KRAFT_ADMIN_EMAIL, Env:KRAFT_ADMIN_PASSWORD, Env:KRAFT_ADMIN_NICKNAME -ErrorAction SilentlyContinue
}
```

- 종료 코드가 0이 아니면 실패다.
- 로컬 DB에는 `prod` 대신 `local`을 쓴다. 생성할 때 `KRAFT_ADMIN_NICKNAME`으로 닉네임을 바꿀 수 있다(기본 `관리자`).
- 관리자가 이미 있거나 같은 이메일의 계정이 있으면 승격하지 않고 중단한다.
- 비밀번호 재설정: 본인 확인 후 실행하고 **앱을 재시작**해 기존 세션을 만료시킨다. 이전 화면이 로그아웃되고 새 비밀번호로 로그인되는지 확인한다.

## 회원 가입

이메일 인증번호(5분 유효, 5회 시도, 60초 뒤 재발송), 닉네임 중복 확인, 비밀번호 재입력을 거친다. 이메일 인증 후 10분 안에 가입해야 한다. 로컬에서는 메일이 밖으로 나가지 않으며 <http://localhost:8025>(Mailpit)에서 확인한다. 인증번호는 메모리에만 있어 재시작하면 다시 받아야 한다.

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

## 데이터 보존

댓글 삭제는 화면에서 가릴 뿐이다. 원문과 작성자 참조는 글이 삭제될 때까지 DB에 남고, 백업에도 남는다. 자동 정리는 없다. 보존 기간과 원문 정리 방식은 아직 정하지 않았다.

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
| 2027-01-01 | 배포 리허설 DB(`deploy/backup.sh` 덤프) → 일회용 컨테이너 | 2 → 2 | 1 → 1 | 1 → 1 | 1 → 1 | 일치 (`CHECKSUM TABLE`, 한글·이모지 본문 확인) |

운영 DB로는 아직 훈련하지 않았다. 첫 배포 전에 다시 수행한다.

## 배포 전후 점검

- 배포 전: 백업과 복원 확인, 비밀값·테스트 계정·개발 콘솔 노출 점검. 복원 대상에서는 사용자·관리자·글·댓글·삭제 표시 수, 작성자 참조, 한글·이모지 본문을 대조하고 백업 시각과 소요 시간을 남긴다.
- V6은 글·댓글에 `version` 열을 더한다. 이전 빌드는 이 열을 쓰지 않아도 동작하지만(기본값 0), 되돌리면 편집 충돌 검사가 사라진다.
- V7은 댓글에 `parent_id` 열(답글)을 더한다. 이전 빌드도 동작하지만, 되돌리면 답글이 일반 댓글처럼 작성 순서대로 보인다.
- 이전에 소셜 로그인 키를 배포 환경에 넣은 적이 있다면 사용처를 확인하고 제공자 콘솔에서 폐기한다.
- 배포 직후: 방문자 조회 → 회원 댓글 등록 → 회원 글 작성 거부 → 관리자 글 작성·삭제.
- 로그의 `요청 제한 차단`, 로그인 실패 급증, 5xx, DB 오류를 지켜본다.
- 권한 우회나 데이터 손실이 확인되면 쓰기를 중단하고, DB 호환성을 확인한 뒤 이전 빌드로 돌아간다.

## 알려진 제한

- 요청 제한은 메모리에만 있다(서버 1대 기준, 재시작 시 초기화). 주소 10만 개가 차면 새 주소를 429로 거절하고, 인증번호는 1만 건이 차면 새 발송을 거절한다.
- 세션도 메모리에 있어 재시작하면 모두 로그아웃된다.
