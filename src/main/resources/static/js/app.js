(() => {
    const meta = name => document.querySelector(`meta[name="${name}"]`)?.content;

    async function send(method, url, body) {
        const headers = {[meta('_csrf_header')]: meta('_csrf')};
        if (body) headers['Content-Type'] = 'application/json';
        const response = await fetch(url, {method, headers, body: body && JSON.stringify(body)});
        if (response.ok) return response.status === 204 ? null : response.json();
        const error = await response.json().catch(() => ({}));
        const fields = (error.fieldErrors || []).map(field => field.message).join(' ');
        const failure = new Error(fields || error.message || '요청을 처리하지 못했습니다.');
        failure.code = error.code;
        throw failure;
    }

    // 저장 버튼 중복 클릭을 막고 실패 사유를 폼에 표시한다. 입력한 내용은 유지된다.
    // 버튼은 이벤트를 연결한 뒤에야 활성화한다. 성공하면 화면을 옮기므로 다시 켜지 않는다.
    function onSubmit(form, handler, latest) {
        if (!form) return;
        const button = form.querySelector('button[type="submit"]');
        const message = form.querySelector('.error');
        form.addEventListener('submit', async event => {
            event.preventDefault();
            if (button.disabled) return;
            button.disabled = true;
            message.textContent = '';
            try {
                await handler();
            } catch (error) {
                message.textContent = error.message;
                // 입력한 내용은 두고 최신본은 새 탭에서 읽게 한다.
                if (error.code === 'EDIT_CONFLICT' && latest) {
                    const link = document.createElement('a');
                    link.href = latest();
                    link.target = '_blank';
                    link.textContent = '최신 내용 보기';
                    message.append(' ', link);
                }
                button.disabled = false;
            }
        });
        button.disabled = false;
        form.querySelector('.script-notice')?.remove();
        window.addEventListener('pageshow', event => {
            if (event.persisted) button.disabled = false;
        });
    }

    // 주소에서 # 뒤만 달라지면 브라우저가 다시 읽지 않는다.
    function moveTo(url) {
        const target = new URL(url, location.href);
        if (target.pathname === location.pathname && target.search === location.search) {
            location.hash = target.hash;
            location.reload();
        } else {
            location.assign(target);
        }
    }

    // 서버와 같은 단위(문자 수 또는 UTF-8 바이트)로 길이를 보여 준다.
    document.querySelectorAll('[data-max-chars], [data-max-bytes]').forEach(field => {
        const bytes = field.dataset.maxBytes;
        const max = Number(bytes || field.dataset.maxChars);
        const counter = document.createElement('small');
        counter.className = 'muted counter';
        const update = () => {
            const length = bytes ? new TextEncoder().encode(field.value).length : [...field.value].length;
            counter.textContent = `${length.toLocaleString()} / ${max.toLocaleString()}${bytes ? '바이트' : '자'}`;
            counter.classList.toggle('error', length > max);
        };
        field.after(counter);
        field.addEventListener('input', update);
        field.form?.addEventListener('reset', () => setTimeout(update));
        update();
    });

    const postForm = document.getElementById('post-form');
    onSubmit(postForm, async () => {
        const body = {title: postForm.elements.title.value, content: postForm.elements.content.value};
        if (postForm.dataset.version) body.version = Number(postForm.dataset.version);
        const result = await send(postForm.dataset.method, postForm.dataset.url, body);
        location.href = postForm.dataset.base + result.id;
    }, () => postForm.dataset.url.replace('/api/v1', ''));

    const commentForm = document.getElementById('comment-form');
    onSubmit(commentForm, async () => {
        const result = await send('POST', commentForm.dataset.url,
            {content: commentForm.elements.content.value});
        // 새 댓글에도 수정·삭제 버튼이 필요하므로 그 댓글이 있는 페이지를 다시 읽는다.
        commentForm.reset();
        moveTo(`${commentForm.dataset.page}?commentPage=${result.page}#comment-${result.id}`);
    });

    const signupForm = document.getElementById('signup-form');
    if (signupForm) {
        const fields = signupForm.elements;
        const api = signupForm.dataset.api;
        const show = (id, text) => document.getElementById(id).textContent = text;
        // 상태 영역마다 순번을 두고, 그 사이 입력이 바뀌었거나 새 요청이 있으면 늦은 응답을 버린다.
        const latest = {};
        const begin = status => latest[status] = (latest[status] || 0) + 1;
        const onClick = (id, status, handler) => {
            const button = document.getElementById(id);
            button.addEventListener('click', async () => {
                button.disabled = true;
                const ticket = begin(status);
                let text;
                try {
                    text = await handler();
                } catch (error) {
                    text = error.message;
                } finally {
                    button.disabled = false;
                }
                if (latest[status] === ticket) show(status, text);
            });
            button.disabled = false;
        };
        signupForm.parentElement.querySelector('.script-notice')?.remove();
        onClick('send-code', 'email-status', async () => {
            show('email-status', '보내는 중입니다.');
            await send('POST', `${api}/email-code`, {email: fields.email.value});
            return '인증번호를 보냈습니다. 5분 안에 입력해 주세요.';
        });
        onClick('verify-code', 'email-status', async () => {
            await send('POST', `${api}/email-verification`, {email: fields.email.value, code: fields.code.value});
            return '이메일 인증이 완료됐습니다.';
        });
        onClick('check-nickname', 'nickname-status', async () => {
            const result = await send('POST', `${api}/nickname-check`, {nickname: fields.nickname.value});
            return result.available ? '사용할 수 있는 닉네임입니다.' : '이미 사용 중인 닉네임입니다.';
        });
        // 값을 바꾸면 이전 확인 결과를 지운다.
        for (const [field, status] of [[fields.email, 'email-status'], [fields.nickname, 'nickname-status']]) {
            field.addEventListener('input', () => {
                begin(status);
                show(status, '');
            });
        }
        const compare = () => show('password-status', !fields.passwordConfirm.value ? ''
            : fields.password.value === fields.passwordConfirm.value ? '비밀번호가 일치합니다.' : '비밀번호가 일치하지 않습니다.');
        fields.password.addEventListener('input', compare);
        fields.passwordConfirm.addEventListener('input', compare);
        // 인증번호 칸의 Enter는 가입이 아니라 확인이다.
        fields.code.addEventListener('keydown', event => {
            if (event.key !== 'Enter') return;
            event.preventDefault();
            document.getElementById('verify-code').click();
        });
    }

    document.querySelectorAll('.comment-reply').forEach(form => {
        const open = form.closest('li').querySelector('[data-reply]');
        open.addEventListener('click', () => {
            form.hidden = false;
            form.elements.content.focus();
        });
        form.addEventListener('reset', () => {
            form.hidden = true;
            open.focus();
        });
        onSubmit(form, async () => {
            const result = await send('POST', form.dataset.url,
                {content: form.elements.content.value, parentId: Number(form.dataset.parent)});
            form.reset();
            moveTo(`${form.dataset.page}?commentPage=${result.page}#comment-${result.id}`);
        });
    });

    document.querySelectorAll('.comment-edit').forEach(form => {
        const item = form.closest('li');
        const toggle = editing => {
            form.hidden = !editing;
            item.querySelector(':scope > .text').hidden = editing;
            item.querySelector(':scope > .actions').hidden = editing;
            const reply = item.querySelector(':scope > .comment-reply');
            if (editing && reply) reply.hidden = true;
        };
        item.querySelector('[data-edit]').addEventListener('click', () => {
            toggle(true);
            form.elements.content.focus();
        });
        form.addEventListener('reset', () => {
            toggle(false);
            item.querySelector('[data-edit]').focus();
        });
        onSubmit(form, async () => {
            await send('PUT', form.dataset.url,
                {content: form.elements.content.value, version: Number(form.dataset.version)});
            location.reload();
        }, () => location.href);
    });

    document.querySelectorAll('[data-delete]').forEach(button => button.addEventListener('click', async () => {
        if (!confirm(button.dataset.confirm)) return;
        button.disabled = true;
        try {
            await send('DELETE', button.dataset.url);
            if (button.dataset.next) location.href = button.dataset.next;
            else location.reload();
        } catch (error) {
            alert(error.message);
            button.disabled = false;
        }
    }));
})();
