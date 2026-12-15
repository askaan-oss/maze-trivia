/* ===================================================================
   Multiplayer Maze Trivia — UI Controller
   Quản lý Modal câu hỏi TRIVIA, Toast phản hồi & Giao diện Bục nhận giải
   Phong cách "Cartographer's Ink" — Tuyệt đối không dùng Emoji
   =================================================================== */

class UIController {
    constructor() {
        this.modal = document.getElementById('trivia-modal');
        this.questionContent = document.getElementById('trivia-question');
        this.optionsContainer = document.getElementById('trivia-options');
        this.toast = document.getElementById('toast');
        this.toastTimeout = null;

        this.viewGame = document.getElementById('view-game');
        this.viewPodium = document.getElementById('view-podium');
        this.podiumList = document.getElementById('podium-list');
        this.spectatorBadge = document.getElementById('spectator-badge');
        this.podiumTimer = document.getElementById('podium-timer');

        this.isModalOpen = false;
        this.isAnswering = false;
    }

    showTrivia(data) {
        if (!this.modal || !data) return;

        this.isModalOpen = true;
        this.isAnswering = false;

        this.questionContent.textContent = data.q || "Nội dung câu hỏi khảo sát...";
        this.optionsContainer.innerHTML = '';

        const opts = data.opts || [];
        const optKeys = ['A', 'B', 'C', 'D'];

        opts.forEach((optText, index) => {
            const btn = document.createElement('button');
            btn.className = 'opt-btn';

            const optKeySpan = document.createElement('span');
            optKeySpan.className = 'opt-key';
            optKeySpan.textContent = optKeys[index];

            const optTextSpan = document.createElement('span');
            optTextSpan.textContent = optText;

            btn.appendChild(optKeySpan);
            btn.appendChild(optTextSpan);
            btn.dataset.opt = optKeys[index];

            btn.addEventListener('click', (e) => {
                e.preventDefault();
                if (this.isAnswering) return; // Chống double click
                this.isAnswering = true;

                // Khóa tất cả nút lựa chọn
                const allBtns = this.optionsContainer.querySelectorAll('.opt-btn');
                allBtns.forEach(b => b.disabled = true);
                btn.style.background = '#DFD6C5';
                btn.style.borderColor = 'var(--accent-cobalt)';

                // Gửi gói tin ANS lên server
                window.network.send({
                    t: 'ANS',
                    opt: btn.dataset.opt
                });
            });

            this.optionsContainer.appendChild(btn);
        });

        this.modal.style.display = 'flex';
    }

    hideTrivia() {
        if (this.modal) {
            this.modal.style.display = 'none';
        }
        this.isModalOpen = false;
        this.isAnswering = false;
    }

    showToast(message, type = 'info') {
        if (!this.toast) return;

        if (this.toastTimeout) {
            clearTimeout(this.toastTimeout);
        }

        this.toast.className = '';
        if (type === 'error') this.toast.classList.add('error');
        if (type === 'success') this.toast.classList.add('success');
        if (type === 'shield') this.toast.classList.add('shield');

        this.toast.textContent = message;
        this.toast.style.display = 'block';

        this.toastTimeout = setTimeout(() => {
            this.toast.style.display = 'none';
        }, 3200);
    }

    showPodium(winners, remMs, isSpectator = false) {
        if (this.viewGame && this.viewPodium) {
            this.viewGame.classList.remove('active');
            this.viewPodium.classList.add('active');
            this.viewPodium.style.display = 'flex';
        }

        this.hideTrivia();

        if (this.spectatorBadge) {
            this.spectatorBadge.style.display = isSpectator ? 'inline-flex' : 'none';
        }

        if (this.podiumTimer && remMs !== undefined) {
            const sec = Math.floor(remMs / 1000);
            const m = Math.floor(sec / 60);
            const s = sec % 60;
            this.podiumTimer.textContent = `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
        }

        if (!this.podiumList) return;
        this.podiumList.innerHTML = '';

        if (!winners || winners.length === 0) {
            const tr = document.createElement('tr');
            const td = document.createElement('td');
            td.colSpan = 5;
            td.className = 'empty-podium';
            td.textContent = (remMs === 0)
                ? 'Mê cung đã sụp đổ — Chưa có ai thoát thành công!'
                : 'Chưa có người chơi nào vượt qua mê cung...';
            tr.appendChild(td);
            this.podiumList.appendChild(tr);
            return;
        }

        winners.forEach((entry) => {
            const tr = document.createElement('tr');

            // Hạng (Rank Badge)
            const tdRank = document.createElement('td');
            const badgeClass = entry.rank <= 3 ? `rank-${entry.rank}-badge` : '';
            tdRank.innerHTML = `<span class="rank-badge ${badgeClass}">${entry.rank}</span>`;

            // Họ và Tên (Dùng textContent chống XSS)
            const tdName = document.createElement('td');
            tdName.textContent = entry.name || 'Thám hiểm gia';

            // MSSV
            const tdMssv = document.createElement('td');
            tdMssv.className = 'podium-mssv';
            tdMssv.textContent = entry.mssv || '---';

            // Thời gian
            const tdTime = document.createElement('td');
            tdTime.className = 'podium-time';
            const sec = (entry.timeMs / 1000).toFixed(1);
            tdTime.textContent = `${sec}s`;

            // Số Mạng còn lại (SVG Heart nét đơn)
            const tdLives = document.createElement('td');
            tdLives.innerHTML = `<span class="podium-lives">${entry.lives} <svg class="icon icon-heart-live" viewBox="0 0 24 24"><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/></svg></span>`;

            tr.appendChild(tdRank);
            tr.appendChild(tdName);
            tr.appendChild(tdMssv);
            tr.appendChild(tdTime);
            tr.appendChild(tdLives);

            this.podiumList.appendChild(tr);
        });
    }
}

window.ui = new UIController();
