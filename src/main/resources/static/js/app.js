(() => {
    const meta = name => document.querySelector(`meta[name="${name}"]`)?.content;

    async function send(method, url, body) {
        const headers = {[meta('_csrf_header')]: meta('_csrf')};
        if (body) headers['Content-Type'] = 'application/json';
        const response = await fetch(url, {method, headers, body: body && JSON.stringify(body)});
        if (response.ok) return response.status === 204 ? null : response.json();
        const error = await response.json().catch(() => ({}));
        const fields = (error.fieldErrors || []).map(field => field.message).join(' ');
        throw new Error(fields || error.message || '요청을 처리하지 못했습니다.');
    }

    // 저장 버튼 중복 클릭을 막고 실패 사유를 폼에 표시한다. 입력한 내용은 유지된다.
    function onSubmit(form, handler) {
        form?.addEventListener('submit', async event => {
            event.preventDefault();
            const button = form.querySelector('button[type="submit"]');
            const message = form.querySelector('.error');
            button.disabled = true;
            message.textContent = '';
            try {
                await handler();
            } catch (error) {
                message.textContent = error.message;
            } finally {
                button.disabled = false;
            }
        });
    }

    const postForm = document.getElementById('post-form');
    onSubmit(postForm, async () => {
        const result = await send(postForm.dataset.method, postForm.dataset.url,
            {title: postForm.elements.title.value, content: postForm.elements.content.value});
        location.href = postForm.dataset.base + result.id;
    });

    const commentForm = document.getElementById('comment-form');
    onSubmit(commentForm, async () => {
        await send('POST', commentForm.dataset.url,
            {content: commentForm.elements.content.value});
        const size = Number(commentForm.dataset.size);
        const lastPage = Math.ceil((Number(commentForm.dataset.total) + 1) / size);
        // 새 댓글에도 수정·삭제 버튼이 필요하므로 마지막 페이지를 다시 읽는다.
        commentForm.reset();
        location.href = `${commentForm.dataset.page}?commentPage=${lastPage}`;
    });

    const signupForm = document.getElementById('signup-form');
    if (signupForm) {
        const fields = signupForm.elements;
        const api = signupForm.dataset.api;
        const show = (id, text) => document.getElementById(id).textContent = text;
        const onClick = (id, status, handler) => {
            const button = document.getElementById(id);
            button.addEventListener('click', async () => {
                button.disabled = true;
                try {
                    show(status, await handler());
                } catch (error) {
                    show(status, error.message);
                } finally {
                    button.disabled = false;
                }
            });
        };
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
        fields.email.addEventListener('input', () => show('email-status', ''));
        fields.nickname.addEventListener('input', () => show('nickname-status', ''));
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

    document.querySelectorAll('.comment-edit').forEach(form => {
        const item = form.closest('li');
        const toggle = editing => {
            form.hidden = !editing;
            item.querySelector(':scope > .text').hidden = editing;
            item.querySelector(':scope > .actions').hidden = editing;
        };
        item.querySelector('[data-edit]').addEventListener('click', () => {
            toggle(true);
            form.elements.content.focus();
        });
        form.addEventListener('reset', () => toggle(false));
        onSubmit(form, async () => {
            await send('PUT', form.dataset.url, {content: form.elements.content.value});
            location.reload();
        });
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
