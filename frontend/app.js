(() => {
  'use strict';

  const MATCH_ID = 'demo';
  const STORAGE_TOKEN = 'krikbuzz_jwt';
  const STORAGE_USER = 'krikbuzz_user';
  const STORAGE_CACHE = 'krikbuzz_offline_match_cache';
  const STORAGE_ALERTS = 'krikbuzz_wicket_alerts';

  const state = {
    token: localStorage.getItem(STORAGE_TOKEN) || null,
    user: safeJsonParse(localStorage.getItem(STORAGE_USER), null),
    match: null,
    balls: [],
    ballBySeq: new Map(),
    lastSeq: 0,
    selectedBucket: '0-5',
    authMode: 'login',
    activeTab: 'live-feed',
    ws: null,
    wsReconnectDelay: 1000,
    wsReconnectTimer: null,
    wsPingTimer: null,
    wicketAlertsEnabled: localStorage.getItem(STORAGE_ALERTS) === 'true',
    scorecardExpanded: false,
  };

  function safeJsonParse(raw, fallback) {
    try {
      return raw ? JSON.parse(raw) : fallback;
    } catch {
      return fallback;
    }
  }

  const $ = (id) => document.getElementById(id);

  // ---------- Utilities ----------
  function escapeHtml(str) {
    const div = document.createElement('div');
    div.textContent = str == null ? '' : String(str);
    return div.innerHTML;
  }

  function initials(name) {
    if (!name) return '?';
    const parts = String(name).trim().split(/\s+/);
    return ((parts[0]?.[0] || '') + (parts[1]?.[0] || '')).toUpperCase() || name[0].toUpperCase();
  }

  function formatTime(iso) {
    if (!iso) return '';
    try {
      return new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
    } catch {
      return '';
    }
  }

  function showToast(message, isWicket = false) {
    const container = $('toast-container');
    if (!container) return;
    const toast = document.createElement('div');
    toast.className = `toast${isWicket ? ' toast-wicket' : ''}`;
    toast.textContent = message;
    container.appendChild(toast);
    setTimeout(() => {
      toast.remove();
    }, 4500);
  }

  function setFeedback(el, text, kind = 'error') {
    if (!el) return;
    el.textContent = text;
    el.className = `inline-feedback feedback-${kind}`;
    el.classList.remove('hidden');
  }

  function clearFeedback(el) {
    if (!el) return;
    el.classList.add('hidden');
    el.textContent = '';
  }

  async function apiFetch(path, options = {}) {
    const headers = { ...(options.headers || {}) };
    if (options.body && !headers['Content-Type']) {
      headers['Content-Type'] = 'application/json';
    }
    if (state.token) {
      headers['Authorization'] = `Bearer ${state.token}`;
    }
    const res = await fetch(path, { ...options, headers });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      const err = new Error(data.error || `Request failed (${res.status})`);
      err.status = res.status;
      err.data = data;
      throw err;
    }
    return data;
  }

  // ---------- Navigation & Tabs ----------
  function switchTab(tabName) {
    state.activeTab = tabName;
    document.querySelectorAll('.tab-btn').forEach((btn) => {
      const active = btn.dataset.tab === tabName;
      btn.classList.toggle('active', active);
      btn.setAttribute('aria-selected', String(active));
    });
    document.querySelectorAll('.tab-panel').forEach((panel) => {
      const active = panel.id === `panel-${tabName}`;
      panel.classList.toggle('active', active);
      panel.classList.toggle('hidden', !active);
    });
    document.querySelectorAll('.primary-nav .nav-link').forEach((link) => {
      link.classList.toggle('active', link.dataset.tab === tabName && !(tabName === 'live-feed' && link.dataset.nav === 'home'));
    });

    if (tabName === 'predictions') {
      updatePredictionLockNotice();
      if (state.user) loadUserPredictions();
    } else if (tabName === 'leaderboard') {
      loadLeaderboard();
    } else if (tabName === 'fan-chat') {
      loadChatHistory();
    }
  }

  function initTabsAndNav() {
    document.querySelectorAll('.tab-btn').forEach((btn) => {
      btn.addEventListener('click', () => switchTab(btn.dataset.tab));
      btn.addEventListener('keydown', (e) => {
        const tabs = Array.from(document.querySelectorAll('.tab-btn'));
        const idx = tabs.indexOf(btn);
        if (e.key === 'ArrowRight') {
          const next = tabs[(idx + 1) % tabs.length];
          next.focus();
          switchTab(next.dataset.tab);
        } else if (e.key === 'ArrowLeft') {
          const prev = tabs[(idx - 1 + tabs.length) % tabs.length];
          prev.focus();
          switchTab(prev.dataset.tab);
        }
      });
    });

    document.querySelectorAll('.primary-nav .nav-link, .brand').forEach((el) => {
      el.addEventListener('click', (e) => {
        e.preventDefault();
        const tab = el.dataset.tab || 'live-feed';
        switchTab(tab);
        if (el.dataset.nav === 'home') {
          window.scrollTo({ top: 0, behavior: 'smooth' });
        }
      });
    });
  }

  // ---------- Auth UI ----------
  function renderAuthUI() {
    const guest = $('auth-guest-actions');
    const authed = $('auth-user-actions');
    const simBtn = $('admin-sim-btn');

    if (state.user && state.token) {
      guest.classList.add('hidden');
      authed.classList.remove('hidden');
      $('user-display-name').textContent = state.user.name;
      $('user-display-role').textContent = state.user.role;
      $('user-avatar-initials').textContent = initials(state.user.name);
      simBtn.classList.toggle('hidden', state.user.role !== 'admin');
    } else {
      guest.classList.remove('hidden');
      authed.classList.add('hidden');
      simBtn.classList.add('hidden');
    }
  }

  function openAuthModal(mode = 'login') {
    setAuthMode(mode);
    clearFeedback($('auth-error'));
    $('auth-modal').classList.remove('hidden');
    setTimeout(() => {
      if (mode === 'signup') $('auth-name').focus();
      else $('auth-email').focus();
    }, 30);
  }

  function closeAuthModal() {
    $('auth-modal').classList.add('hidden');
  }

  function setAuthMode(mode) {
    state.authMode = mode;
    const isSignup = mode === 'signup';
    $('mode-login-btn').classList.toggle('active', !isSignup);
    $('mode-signup-btn').classList.toggle('active', isSignup);
    $('auth-name-group').classList.toggle('hidden', !isSignup);
    $('auth-modal-title').textContent = isSignup ? 'Create your Fan account' : 'Sign in to Krikbuzz Live';
    $('auth-submit-btn').textContent = isSignup ? 'Create Account' : 'Login';
    $('auth-password').autocomplete = isSignup ? 'new-password' : 'current-password';
    clearFeedback($('auth-error'));
  }

  function initAuth() {
    $('open-login-btn').addEventListener('click', () => openAuthModal('login'));
    $('open-signup-btn').addEventListener('click', () => openAuthModal('signup'));
    $('close-auth-modal').addEventListener('click', closeAuthModal);
    $('auth-modal').addEventListener('click', (e) => {
      if (e.target === $('auth-modal')) closeAuthModal();
    });
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && !$('auth-modal').classList.contains('hidden')) {
        closeAuthModal();
      }
    });

    $('mode-login-btn').addEventListener('click', () => setAuthMode('login'));
    $('mode-signup-btn').addEventListener('click', () => setAuthMode('signup'));

    $('toggle-password-btn').addEventListener('click', () => {
      const input = $('auth-password');
      const showing = input.type === 'text';
      input.type = showing ? 'password' : 'text';
      $('toggle-password-btn').textContent = showing ? 'Show' : 'Hide';
    });

    $('logout-btn').addEventListener('click', () => {
      state.token = null;
      state.user = null;
      localStorage.removeItem(STORAGE_TOKEN);
      localStorage.removeItem(STORAGE_USER);
      renderAuthUI();
      renderPredictionsEmpty();
      showToast('Signed out.');
    });

    $('auth-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      clearFeedback($('auth-error'));
      const email = $('auth-email').value.trim();
      const password = $('auth-password').value;
      const name = $('auth-name').value.trim();

      if (!email || !email.includes('@')) {
        setFeedback($('auth-error'), 'Please enter a valid email address.');
        return;
      }
      if (!password || password.length < 6) {
        setFeedback($('auth-error'), 'Password must be at least 6 characters.');
        return;
      }
      if (state.authMode === 'signup' && !name) {
        setFeedback($('auth-error'), 'Please enter your name.');
        return;
      }

      const btn = $('auth-submit-btn');
      btn.disabled = true;
      try {
        const endpoint = state.authMode === 'signup' ? '/api/auth/signup' : '/api/auth/login';
        const body = state.authMode === 'signup' ? { email, password, name } : { email, password };
        const data = await apiFetch(endpoint, { method: 'POST', body: JSON.stringify(body) });
        state.token = data.token;
        state.user = data.user;
        localStorage.setItem(STORAGE_TOKEN, data.token);
        localStorage.setItem(STORAGE_USER, JSON.stringify(data.user));
        renderAuthUI();
        closeAuthModal();
        showToast(`Welcome, ${data.user.name}!`);
        loadUserPredictions();
      } catch (err) {
        setFeedback($('auth-error'), err.message);
      } finally {
        btn.disabled = false;
      }
    });

    $('admin-sim-btn').addEventListener('click', async () => {
      const btn = $('admin-sim-btn');
      btn.disabled = true;
      try {
        await apiFetch(`/api/matches/${MATCH_ID}/simulate`, { method: 'POST' });
        showToast('Simulated 1 delivery.');
      } catch (err) {
        showToast(err.message);
      } finally {
        btn.disabled = false;
      }
    });

    renderAuthUI();
  }

  // ---------- Scoreboard & Scorecard Rendering ----------
  function renderMatchState(m) {
    if (!m) return;
    state.match = m;
    try {
      localStorage.setItem(STORAGE_CACHE, JSON.stringify(m));
    } catch {}

    $('match-title').textContent = m.title;
    $('match-status-label').textContent = m.status;
    $('innings-badge').textContent = `Innings ${m.currentInnings}`;

    const targetBadge = $('target-badge');
    if (m.targetRuns) {
      targetBadge.textContent = `Target ${m.targetRuns}`;
      targetBadge.classList.remove('hidden');
    } else {
      targetBadge.classList.add('hidden');
    }

    const battingFull = m.battingTeamCode === m.teamACode ? m.teamA : m.teamB;
    const bowlingFull = m.bowlingTeamCode === m.teamACode ? m.teamA : m.teamB;
    $('batting-team-badge').textContent = m.battingTeamCode;
    $('batting-team-name').textContent = battingFull;
    $('bowling-team-sub').textContent = `vs ${bowlingFull}`;

    $('score-runs-wickets').textContent = `${m.runs}/${m.wickets}`;
    $('score-overs').textContent = m.overs;
    $('metric-crr').textContent = Number(m.runRate || 0).toFixed(2);
    $('metric-rrr').textContent = m.requiredRunRate != null ? Number(m.requiredRunRate).toFixed(2) : '—';
    $('metric-extras').textContent = String(m.extras ?? 0);
    $('metric-inn1').textContent = m.innings1Runs != null
      ? `${m.innings1Runs}/${m.innings1Wickets} (${m.innings1Overs})`
      : '—';

    const resultEl = $('match-result-text');
    if (m.resultText) {
      resultEl.textContent = m.resultText;
      resultEl.classList.remove('hidden');
    } else {
      resultEl.classList.add('hidden');
    }

    // Crease info
    const strikerObj = (m.batters || []).find((b) => b.name === m.striker);
    const nonStrikerObj = (m.batters || []).find((b) => b.name === m.nonStriker);
    const batterLines = [];
    if (m.striker) {
      batterLines.push(`${m.striker}* ${strikerObj ? `${strikerObj.runs}(${strikerObj.balls})` : ''}`);
    }
    if (m.nonStriker) {
      batterLines.push(`${m.nonStriker} ${nonStrikerObj ? `${nonStrikerObj.runs}(${nonStrikerObj.balls})` : ''}`);
    }
    $('crease-batters').textContent = batterLines.join(' · ') || '—';

    const bowlerObj = (m.bowlers || []).find((bw) => bw.name === m.currentBowler);
    $('crease-bowler').textContent = m.currentBowler
      ? `${m.currentBowler}${bowlerObj ? ` ${bowlerObj.wickets}/${bowlerObj.runsConceded} (${bowlerObj.overs})` : ''}`
      : '—';

    // Recent deliveries strip
    const recentStrip = $('recent-balls-strip');
    const recent = (m.recentBalls || []).slice(-12);
    recentStrip.innerHTML = recent.map((b) => {
      let label = String(b.runs);
      let cls = 'ball-dot-pill';
      if (b.wicket) { label = 'W'; cls += ' ball-wicket'; }
      else if (b.extraType === 'WIDE') { label = b.extras > 1 ? `${b.extras}wd` : 'WD'; cls += ' ball-extra'; }
      else if (b.extraType === 'NO_BALL') { label = `${b.runs}nb`; cls += ' ball-extra'; }
      else if (b.runsOffBat === 6) { label = '6'; cls += ' ball-six'; }
      else if (b.runsOffBat === 4) { label = '4'; cls += ' ball-boundary'; }
      return `<span class="${cls}" title="${escapeHtml(b.over + '.' + b.ballInOver + ': ' + b.bowler + ' to ' + b.batter)}">${escapeHtml(label)}</span>`;
    }).join('');

    // Full scorecard tables
    $('batting-table-body').innerHTML = (m.batters || []).map((b) => `
      <tr>
        <td>
          <strong>${escapeHtml(b.name)}${b.onStrike && !b.out ? '*' : ''}</strong>
          <div style="font-size:0.75rem;color:var(--text-muted)">${b.out ? escapeHtml(b.dismissalText || 'out') : 'not out'}</div>
        </td>
        <td><strong>${b.runs}</strong></td>
        <td>${b.balls}</td>
        <td>${b.fours}</td>
        <td>${b.sixes}</td>
        <td>${Number(b.strikeRate).toFixed(1)}</td>
      </tr>
    `).join('') || '<tr><td colspan="6">Waiting for deliveries…</td></tr>';

    $('bowling-table-body').innerHTML = (m.bowlers || []).map((bw) => `
      <tr>
        <td><strong>${escapeHtml(bw.name)}${bw.current ? ' •' : ''}</strong></td>
        <td>${escapeHtml(bw.overs)}</td>
        <td>${bw.runsConceded}</td>
        <td><strong>${bw.wickets}</strong></td>
        <td>${Number(bw.economy).toFixed(2)}</td>
      </tr>
    `).join('') || '<tr><td colspan="5">Waiting for deliveries…</td></tr>';

    updatePredictionOverOptions();
    updatePredictionLockNotice();
  }

  // ---------- Live Feed ----------
  function addOrUpdateBall(ball, prepend = true) {
    if (!ball || typeof ball.seq !== 'number') return;
    const isNew = !state.ballBySeq.has(ball.seq);
    state.ballBySeq.set(ball.seq, ball);
    if (ball.seq > state.lastSeq) {
      state.lastSeq = ball.seq;
      $('ws-seq-badge').textContent = `seq ${state.lastSeq}`;
    }

    if (isNew) {
      state.balls.push(ball);
      state.balls.sort((a, b) => b.seq - a.seq);
      if (state.balls.length > 80) {
        const trimmed = state.balls.slice(0, 80);
        state.balls = trimmed;
      }
      renderLiveFeed();
    } else if (prepend) {
      renderLiveFeed();
    }
  }

  function updateCommentaryForSeq(seq, commentary) {
    const existing = state.ballBySeq.get(seq);
    if (existing) {
      existing.commentary = commentary;
    }
    const el = document.querySelector(`[data-commentary-seq="${seq}"]`);
    if (el) {
      el.textContent = commentary;
      el.classList.remove('feed-commentary-pending');
    }
  }

  function renderLiveFeed() {
    const list = $('live-feed-list');
    $('feed-count-badge').textContent = `${state.balls.length} balls`;
    if (state.balls.length === 0) {
      list.innerHTML = '<div class="empty-state">Waiting for the next delivery…</div>';
      return;
    }

    list.innerHTML = state.balls.map((b) => {
      let badgeText = `${b.runs} run${b.runs === 1 ? '' : 's'}`;
      let badgeCls = 'outcome-badge';
      if (b.wicket) {
        badgeText = `WICKET · ${b.wicketType || 'Out'}`;
        badgeCls += ' outcome-wicket';
      } else if (b.extraType === 'WIDE') {
        badgeText = `WIDE · ${b.extras}`;
        badgeCls += ' outcome-extra';
      } else if (b.extraType === 'NO_BALL') {
        badgeText = `NO BALL · ${b.runs}`;
        badgeCls += ' outcome-extra';
      } else if (b.runsOffBat === 6) {
        badgeText = 'SIX · 6';
        badgeCls += ' outcome-six';
      } else if (b.runsOffBat === 4) {
        badgeText = 'FOUR · 4';
        badgeCls += ' outcome-four';
      } else if (b.runs === 0) {
        badgeText = 'DOT · 0';
      }

      const commentaryText = b.commentary || 'Generating AI commentary…';
      const pendingCls = b.commentary ? '' : ' feed-commentary-pending';

      return `
        <article class="feed-card${b.wicket ? ' feed-card-wicket' : ''}">
          <div class="feed-over-badge tabular">
            ${escapeHtml(b.over)}.${escapeHtml(b.ballInOver)}
            <span class="feed-seq-sub">Inn ${b.innings} · #${b.seq}</span>
          </div>
          <div>
            <div class="feed-matchup">${escapeHtml(b.bowler)} to ${escapeHtml(b.batter)}</div>
            <p class="feed-commentary${pendingCls}" data-commentary-seq="${b.seq}">${escapeHtml(commentaryText)}</p>
          </div>
          <div class="feed-outcome tabular">
            <span class="${badgeCls}">${escapeHtml(badgeText)}</span>
            <span class="muted-meta">${escapeHtml(b.battingTeam)} ${b.teamRuns}/${b.teamWickets} (${escapeHtml(b.overs)})</span>
          </div>
        </article>
      `;
    }).join('');
  }

  // ---------- Predictions ----------
  function isOverLockedClient(innings, over) {
    const m = state.match;
    if (!m) return false;
    if (m.status !== 'LIVE') return true;
    if (innings < m.currentInnings) return true;
    if (innings > m.currentInnings) return false;
    return m.legalBalls >= (over - 1) * 6 + 1;
  }

  function updatePredictionOverOptions() {
    const select = $('pred-over');
    const innings = Number($('pred-innings').value || 1);
    const prevVal = Number(select.value || 1);
    let firstOpen = null;
    const opts = [];
    for (let o = 1; o <= 20; o++) {
      const locked = isOverLockedClient(innings, o);
      if (!locked && firstOpen === null) firstOpen = o;
      opts.push(`<option value="${o}">Over ${o}${locked ? ' (Locked)' : ' (Open)'}</option>`);
    }
    select.innerHTML = opts.join('');
    if (!isOverLockedClient(innings, prevVal) && prevVal >= 1 && prevVal <= 20) {
      select.value = String(prevVal);
    } else if (firstOpen !== null) {
      select.value = String(firstOpen);
    } else {
      select.value = String(prevVal);
    }
  }

  function updatePredictionLockNotice() {
    const innings = Number($('pred-innings').value || 1);
    const over = Number($('pred-over').value || 1);
    const locked = isOverLockedClient(innings, over);
    const notice = $('pred-lock-notice');
    if (locked) {
      notice.textContent = `Innings ${innings}, Over ${over} has already started and is locked. Select an upcoming open over.`;
      notice.classList.remove('hidden');
    } else {
      notice.classList.add('hidden');
    }
  }

  function renderPredictionsEmpty() {
    $('prediction-history-empty').classList.remove('hidden');
    $('prediction-history-wrap').classList.add('hidden');
    $('pred-total-points').textContent = '0 pts';
  }

  async function loadUserPredictions() {
    if (!state.token || !state.user) {
      renderPredictionsEmpty();
      return;
    }
    try {
      const data = await apiFetch(`/api/matches/${MATCH_ID}/predictions`);
      const preds = data.predictions || [];
      const totalPts = preds.reduce((sum, p) => sum + (p.pointsAwarded || 0), 0);
      $('pred-total-points').textContent = `${totalPts} pts`;
      if (preds.length === 0) {
        $('prediction-history-empty').textContent = 'No predictions submitted yet.';
        $('prediction-history-empty').classList.remove('hidden');
        $('prediction-history-wrap').classList.add('hidden');
        return;
      }
      $('prediction-history-empty').classList.add('hidden');
      $('prediction-history-wrap').classList.remove('hidden');
      $('prediction-history-body').innerHTML = preds.map((p) => {
        const tagCls = `status-${(p.status || 'pending').toLowerCase()}`;
        const lockLabel = p.status === 'PENDING' ? (p.locked ? ' · Locked' : ' · Open') : '';
        return `
          <tr>
            <td>Inn ${p.innings} · Ov ${p.over}</td>
            <td><strong>${escapeHtml(p.bucket)}</strong></td>
            <td>${p.actualOverRuns != null ? `${p.actualOverRuns} runs` : '—'}</td>
            <td><span class="status-tag ${tagCls}">${escapeHtml(p.status)}${lockLabel}</span></td>
            <td><strong>+${p.pointsAwarded}</strong></td>
          </tr>
        `;
      }).join('');
    } catch {
      // Ignore transient errors
    }
  }

  function initPredictions() {
    updatePredictionOverOptions();
    $('pred-innings').addEventListener('change', () => {
      updatePredictionOverOptions();
      updatePredictionLockNotice();
    });
    $('pred-over').addEventListener('change', updatePredictionLockNotice);

    document.querySelectorAll('.bucket-pill').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.selectedBucket = btn.dataset.bucket;
        document.querySelectorAll('.bucket-pill').forEach((b) => {
          const active = b === btn;
          b.classList.toggle('active', active);
          b.setAttribute('aria-pressed', String(active));
        });
      });
    });

    $('prediction-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      clearFeedback($('pred-feedback'));
      if (!state.token) {
        openAuthModal('login');
        return;
      }
      const innings = Number($('pred-innings').value);
      const over = Number($('pred-over').value);
      const bucket = state.selectedBucket;

      const btn = $('pred-submit-btn');
      btn.disabled = true;
      try {
        await apiFetch(`/api/matches/${MATCH_ID}/predictions`, {
          method: 'POST',
          body: JSON.stringify({ innings, over, bucket }),
        });
        setFeedback($('pred-feedback'), `Prediction locked in: Inn ${innings}, Over ${over} → ${bucket} runs.`, 'success');
        await loadUserPredictions();
        await loadLeaderboard();
      } catch (err) {
        setFeedback($('pred-feedback'), err.message, err.status === 409 ? 'warning' : 'error');
      } finally {
        btn.disabled = false;
      }
    });
  }

  // ---------- Leaderboard ----------
  function renderLeaderboard(entries) {
    const list = $('leaderboard-list');
    const empty = $('leaderboard-empty');
    if (!entries || entries.length === 0) {
      list.innerHTML = '';
      empty.classList.remove('hidden');
      return;
    }
    empty.classList.add('hidden');
    list.innerHTML = entries.map((e) => `
      <div class="leader-row">
        <div class="leader-rank">#${e.rank}</div>
        <div class="leader-avatar">${escapeHtml(initials(e.name))}</div>
        <div>
          <div class="leader-name">${escapeHtml(e.name)}</div>
          <div class="leader-sub">${e.correctPredictions} exact · ${e.partialPredictions} partial · ${e.totalPredictions} picks</div>
        </div>
        <div class="leader-points">${e.totalPoints} pts</div>
      </div>
    `).join('');
  }

  async function loadLeaderboard() {
    try {
      const data = await apiFetch(`/api/matches/${MATCH_ID}/leaderboard`);
      renderLeaderboard(data.leaderboard || []);
    } catch {}
  }

  // ---------- Fan Chat ----------
  function appendChatMessage(msg, scroll = true) {
    const box = $('chat-messages-box');
    if (!box) return;
    if (box.querySelector(`[data-chat-id="${msg.id}"]`)) return;
    const empty = box.querySelector('.empty-state');
    if (empty) empty.remove();

    const el = document.createElement('div');
    el.className = 'chat-item';
    el.dataset.chatId = String(msg.id);
    el.innerHTML = `
      <div class="chat-avatar">${escapeHtml(initials(msg.userName))}</div>
      <div class="chat-bubble">
        <div class="chat-meta">
          <span class="chat-author">${escapeHtml(msg.userName)}</span>
          <span class="chat-time">${escapeHtml(formatTime(msg.createdAt))}</span>
        </div>
        <p class="chat-text">${escapeHtml(msg.text)}</p>
      </div>
    `;
    box.appendChild(el);
    if (scroll) {
      box.scrollTop = box.scrollHeight;
    }
  }

  async function loadChatHistory() {
    try {
      const data = await apiFetch(`/api/matches/${MATCH_ID}/chat`);
      const box = $('chat-messages-box');
      box.innerHTML = '';
      const msgs = data.messages || [];
      if (msgs.length === 0) {
        box.innerHTML = '<div class="empty-state">No fan messages yet. Start the conversation!</div>';
        return;
      }
      msgs.forEach((m) => appendChatMessage(m, false));
      box.scrollTop = box.scrollHeight;
    } catch {}
  }

  function initChat() {
    $('chat-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      clearFeedback($('chat-feedback'));
      if (!state.token) {
        openAuthModal('login');
        return;
      }
      const input = $('chat-input');
      const text = input.value.trim();
      if (!text) {
        setFeedback($('chat-feedback'), 'Please enter a message before sending.', 'warning');
        return;
      }

      const btn = $('chat-send-btn');
      btn.disabled = true;
      try {
        const saved = await apiFetch(`/api/matches/${MATCH_ID}/chat`, {
          method: 'POST',
          body: JSON.stringify({ text }),
        });
        input.value = '';
        appendChatMessage(saved, true);
      } catch (err) {
        const kind = err.status === 429 || err.status === 422 ? 'warning' : 'error';
        setFeedback($('chat-feedback'), err.message, kind);
      } finally {
        btn.disabled = false;
      }
    });
  }

  // ---------- Ask the Match + Voice ----------
  async function submitAskQuestion(question) {
    const q = question.trim();
    if (!q) return;

    const history = $('ask-history');
    const userBubble = document.createElement('div');
    userBubble.className = 'ask-bubble ask-user';
    userBubble.innerHTML = `<div class="ask-bubble-body">${escapeHtml(q)}</div>`;
    history.appendChild(userBubble);

    const typingBubble = document.createElement('div');
    typingBubble.className = 'ask-bubble ask-ai';
    typingBubble.innerHTML = `
      <div class="ask-bubble-avatar" aria-hidden="true">✦</div>
      <div class="ask-bubble-body"><div class="typing-dots"><span></span><span></span><span></span></div></div>
    `;
    history.appendChild(typingBubble);
    history.scrollTop = history.scrollHeight;

    $('ask-submit-btn').disabled = true;
    try {
      const res = await apiFetch(`/api/matches/${MATCH_ID}/ask`, {
        method: 'POST',
        body: JSON.stringify({ question: q }),
      });
      typingBubble.querySelector('.ask-bubble-body').textContent = res.answer;
    } catch (err) {
      typingBubble.querySelector('.ask-bubble-body').textContent = `Unable to answer right now: ${err.message}`;
    } finally {
      $('ask-submit-btn').disabled = false;
      history.scrollTop = history.scrollHeight;
    }
  }

  function initAskMatch() {
    $('ask-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      const input = $('ask-input');
      const q = input.value.trim();
      if (!q) return;
      input.value = '';
      await submitAskQuestion(q);
    });

    document.querySelectorAll('.chip-btn').forEach((chip) => {
      chip.addEventListener('click', () => {
        submitAskQuestion(chip.dataset.question || chip.textContent);
      });
    });

    const voiceBtn = $('voice-ask-btn');
    const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRec) {
      voiceBtn.title = 'Voice input unavailable in this browser';
    }
    voiceBtn.addEventListener('click', () => {
      if (!SpeechRec) {
        showToast('Voice recognition is not supported in this browser.');
        return;
      }
      const recognition = new SpeechRec();
      recognition.lang = 'en-IN';
      recognition.interimResults = false;
      voiceBtn.disabled = true;
      showToast('Listening for your match question…');
      recognition.onresult = (event) => {
        const transcript = event.results[0]?.[0]?.transcript || '';
        if (transcript) {
          $('ask-input').value = transcript;
          submitAskQuestion(transcript);
        }
      };
      recognition.onerror = () => showToast('Could not capture voice input.');
      recognition.onend = () => { voiceBtn.disabled = false; };
      recognition.start();
    });
  }

  // ---------- Bonus Controls: Scorecard, AI Summary, Wicket Alerts, Offline ----------
  function initBonusControls() {
    $('toggle-scorecard-btn').addEventListener('click', () => {
      state.scorecardExpanded = !state.scorecardExpanded;
      $('full-scorecard-panel').classList.toggle('hidden', !state.scorecardExpanded);
      $('toggle-scorecard-btn').setAttribute('aria-expanded', String(state.scorecardExpanded));
      $('toggle-scorecard-btn').textContent = state.scorecardExpanded ? 'Hide Full Scorecard' : 'View Full Scorecard';
    });

    $('generate-summary-btn').addEventListener('click', async () => {
      const btn = $('generate-summary-btn');
      btn.disabled = true;
      btn.textContent = 'Generating…';
      try {
        const res = await apiFetch(`/api/matches/${MATCH_ID}/innings-summary`, { method: 'POST' });
        $('ai-summary-text').textContent = res.summary;
        $('ai-summary-source').textContent = `Source: ${res.source || 'ai'}`;
        $('ai-summary-highlights').innerHTML = (res.highlights || [])
          .map((h) => `<li>${escapeHtml(h)}</li>`)
          .join('');
        $('ai-summary-panel').classList.remove('hidden');
      } catch (err) {
        showToast(err.message);
      } finally {
        btn.disabled = false;
        btn.textContent = 'AI Innings Highlights';
      }
    });

    const alertBtn = $('wicket-alerts-btn');
    const syncAlertBtn = () => {
      alertBtn.setAttribute('aria-pressed', String(state.wicketAlertsEnabled));
      alertBtn.style.borderColor = state.wicketAlertsEnabled ? 'var(--wicket)' : '';
    };
    syncAlertBtn();

    alertBtn.addEventListener('click', async () => {
      state.wicketAlertsEnabled = !state.wicketAlertsEnabled;
      localStorage.setItem(STORAGE_ALERTS, String(state.wicketAlertsEnabled));
      syncAlertBtn();
      if (state.wicketAlertsEnabled && 'Notification' in window && Notification.permission === 'default') {
        await Notification.requestPermission().catch(() => {});
      }
      showToast(state.wicketAlertsEnabled ? 'Wicket alerts enabled.' : 'Wicket alerts muted.');
    });

    window.addEventListener('online', () => {
      $('offline-banner').classList.add('hidden');
      connectWebSocket();
    });
    window.addEventListener('offline', () => {
      $('offline-banner').classList.remove('hidden');
      setWsStatus('offline', 'Offline');
    });
  }

  function notifyWicket(ball) {
    if (!ball.wicket) return;
    const msg = `WICKET! ${ball.dismissedBatter || ball.batter} (${ball.wicketType || 'Out'}) · ${ball.battingTeam} ${ball.teamRuns}/${ball.teamWickets}`;
    if (state.wicketAlertsEnabled) {
      showToast(msg, true);
      if ('Notification' in window && Notification.permission === 'granted') {
        try {
          new Notification('Krikbuzz Live · Wicket!', { body: msg });
        } catch {}
      }
    }
  }

  // ---------- WebSocket Realtime with Automatic Reconnect & Seq Replay ----------
  function setWsStatus(kind, label) {
    const pill = $('ws-status-pill');
    pill.className = `ws-pill ws-${kind}`;
    $('ws-status-text').textContent = label;
  }

  function connectWebSocket() {
    if (state.ws && (state.ws.readyState === WebSocket.OPEN || state.ws.readyState === WebSocket.CONNECTING)) {
      return;
    }
    clearTimeout(state.wsReconnectTimer);
    setWsStatus('connecting', 'Reconnecting');

    const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const wsUrl = `${proto}//${window.location.host}/ws?matchId=${encodeURIComponent(MATCH_ID)}&since=${state.lastSeq}`;
    const ws = new WebSocket(wsUrl);
    state.ws = ws;

    ws.onopen = () => {
      state.wsReconnectDelay = 1000;
      setWsStatus('live', 'Live');
      $('offline-banner').classList.add('hidden');
      clearInterval(state.wsPingTimer);
      state.wsPingTimer = setInterval(() => {
        if (ws.readyState === WebSocket.OPEN) {
          ws.send('ping');
        }
      }, 25000);
    };

    ws.onmessage = (event) => {
      const payload = safeJsonParse(event.data, null);
      if (!payload || !payload.type) return;

      if (payload.type === 'ball') {
        if (payload.seq <= state.lastSeq) return; // client-side duplicate guard
        addOrUpdateBall(payload);
        if (payload.matchState) {
          renderMatchState(payload.matchState);
        } else {
          refreshMatchState();
        }
        notifyWicket(payload);
        if (state.user && payload.legal && payload.legalBallNumber % 6 === 0) {
          loadUserPredictions();
        }
      } else if (payload.type === 'commentary') {
        updateCommentaryForSeq(payload.seq, payload.commentary);
      } else if (payload.type === 'leaderboard_update') {
        renderLeaderboard(payload.leaderboard || []);
        if (state.user) loadUserPredictions();
      } else if (payload.type === 'chat') {
        appendChatMessage(payload, true);
      }
    };

    ws.onclose = () => {
      clearInterval(state.wsPingTimer);
      setWsStatus('connecting', 'Reconnecting');
      const delay = state.wsReconnectDelay;
      state.wsReconnectDelay = Math.min(10000, Math.round(state.wsReconnectDelay * 1.5));
      state.wsReconnectTimer = setTimeout(connectWebSocket, delay);
    };

    ws.onerror = () => {
      ws.close();
    };
  }

  async function refreshMatchState() {
    try {
      const data = await apiFetch(`/api/matches/${MATCH_ID}`);
      renderMatchState(data);
    } catch {}
  }

  // ---------- Bootstrap ----------
  async function bootstrap() {
    initTabsAndNav();
    initAuth();
    initPredictions();
    initChat();
    initAskMatch();
    initBonusControls();

    $('refresh-leaderboard-btn').addEventListener('click', loadLeaderboard);

    if ('serviceWorker' in navigator) {
      navigator.serviceWorker.register('/sw.js').catch(() => {});
    }

    // Load cached offline scorecard if present while fetching live DB state
    const cached = safeJsonParse(localStorage.getItem(STORAGE_CACHE), null);
    if (cached) {
      renderMatchState(cached);
    }

    try {
      const [matchRes, ballsRes, leaderRes, chatRes] = await Promise.all([
        apiFetch(`/api/matches/${MATCH_ID}`),
        apiFetch(`/api/matches/${MATCH_ID}/balls?since=0`),
        apiFetch(`/api/matches/${MATCH_ID}/leaderboard`),
        apiFetch(`/api/matches/${MATCH_ID}/chat`),
      ]);
      renderMatchState(matchRes);
      (ballsRes.balls || []).slice(-60).forEach((b) => addOrUpdateBall(b, false));
      renderLiveFeed();
      renderLeaderboard(leaderRes.leaderboard || []);
      const chatBox = $('chat-messages-box');
      chatBox.innerHTML = '';
      if ((chatRes.messages || []).length === 0) {
        chatBox.innerHTML = '<div class="empty-state">No fan messages yet. Start the conversation!</div>';
      } else {
        chatRes.messages.forEach((m) => appendChatMessage(m, false));
      }
      if (state.user) {
        loadUserPredictions();
      }
    } catch {
      $('offline-banner').classList.remove('hidden');
    }

    connectWebSocket();
  }

  document.addEventListener('DOMContentLoaded', bootstrap);
})();
