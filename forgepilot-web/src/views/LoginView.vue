<template>
  <div class="login">
    <div class="bg" aria-hidden="true">
      <div class="bg__grid"></div>
      <div class="bg__horizon"></div>
      <div class="bg__orb bg__orb--a"></div>
      <div class="bg__orb bg__orb--b"></div>
    </div>

    <main class="shell">
      <section class="story">
        <div class="brand">
          <div class="brand__mark" aria-hidden="true">FP</div>
          <div class="brand__text">ForgePilot</div>
        </div>

        <div class="story__body">
          <p class="eyebrow">智能研发平台</p>
          <h1 class="headline">从需求到交付，<br />交给<em>可托管</em>的智能研发</h1>
          <p class="lede">
            智能、可托管的 AI Coding 研发平台。<br />
            把需求、方案与编码，放在同一条可追溯的流水线上。
          </p>
          <ul class="points">
            <li><span class="points__dot" aria-hidden="true"></span>需求澄清与方案生成，过程可托管</li>
            <li><span class="points__dot" aria-hidden="true"></span>节点状态可追踪，结果可验收</li>
            <li><span class="points__dot" aria-hidden="true"></span>模型与工具统一编排，安全登录后进入工作台</li>
          </ul>
        </div>

        <div class="pipeline" aria-hidden="true">
          <div class="pipeline__track">
            <div class="pipeline__step is-done">
              <div class="pipeline__orb">
                <svg width="14" height="14" viewBox="0 0 14 14" fill="none">
                  <path
                    d="M3 7.2 5.8 10 11 4"
                    stroke="currentColor"
                    stroke-width="1.8"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                </svg>
              </div>
              <div class="pipeline__label">需求</div>
            </div>
            <div class="pipeline__step is-done">
              <div class="pipeline__orb">
                <svg width="14" height="14" viewBox="0 0 14 14" fill="none">
                  <path
                    d="M3 7.2 5.8 10 11 4"
                    stroke="currentColor"
                    stroke-width="1.8"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                </svg>
              </div>
              <div class="pipeline__label">方案</div>
            </div>
            <div class="pipeline__step is-current">
              <div class="pipeline__orb">
                <svg width="14" height="14" viewBox="0 0 14 14" fill="none">
                  <path d="M5 3.5v7l6-3.5-6-3.5Z" fill="currentColor" />
                </svg>
              </div>
              <div class="pipeline__label">编码</div>
            </div>
            <div class="pipeline__step">
              <div class="pipeline__orb">
                <svg width="14" height="14" viewBox="0 0 14 14" fill="none">
                  <rect x="3" y="3" width="8" height="8" rx="1.5" stroke="currentColor" stroke-width="1.5" />
                </svg>
              </div>
              <div class="pipeline__label">交付</div>
            </div>
          </div>
        </div>
      </section>

      <section class="panel">
        <form class="card" autocomplete="off" @submit.prevent="submit">
          <h2 class="card__title">登录工作台</h2>
          <p class="card__sub">使用账号密码进入 ForgePilot</p>

          <div class="field field--user">
            <label for="login-username">用户名</label>
            <div class="field__control">
              <input
                id="login-username"
                v-model="username"
                name="username"
                type="text"
                autocomplete="username"
                placeholder="请输入用户名"
                :disabled="loading"
              />
            </div>
          </div>

          <div class="field field--password">
            <label for="login-password">密码</label>
            <div class="field__control">
              <input
                id="login-password"
                v-model="password"
                name="password"
                :type="passwordVisible ? 'text' : 'password'"
                autocomplete="current-password"
                placeholder="请输入密码"
                :disabled="loading"
              />
              <button
                class="toggle-password"
                type="button"
                :aria-label="passwordVisible ? '隐藏密码' : '显示密码'"
                :title="passwordVisible ? '隐藏密码' : '显示密码'"
                :disabled="loading"
                @click="passwordVisible = !passwordVisible"
              >
                <svg width="18" height="18" viewBox="0 0 18 18" fill="none" aria-hidden="true">
                  <path
                    d="M1.8 9s2.6-4.5 7.2-4.5S16.2 9 16.2 9s-2.6 4.5-7.2 4.5S1.8 9 1.8 9Z"
                    stroke="currentColor"
                    stroke-width="1.5"
                  />
                  <circle cx="9" cy="9" r="2.2" stroke="currentColor" stroke-width="1.5" />
                  <path
                    v-if="passwordVisible"
                    d="M3 15 15 3"
                    stroke="currentColor"
                    stroke-width="1.5"
                    stroke-linecap="round"
                  />
                </svg>
              </button>
            </div>
          </div>

          <div v-if="error" class="alert" role="alert">
            <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
              <circle cx="8" cy="8" r="6.25" stroke="currentColor" stroke-width="1.5" />
              <path d="M8 4.8v4.1" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" />
              <circle cx="8" cy="11.1" r="0.8" fill="currentColor" />
            </svg>
            <span>{{ error }}</span>
          </div>

          <button class="submit" type="submit" :class="{ 'is-loading': loading }" :disabled="loading">
            <span class="spinner" aria-hidden="true"></span>
            <span class="submit-label">{{ loading ? '登录中…' : '登录' }}</span>
          </button>
          <p class="card__foot">仅对已授权成员开放</p>
        </form>
      </section>
    </main>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '@/api/http'
import { canAccessPath, firstMenuPath } from '@/domain/menus'
import { useAuthStore } from '@/stores/auth'

const LOGIN_SCREEN_CLASS = 'login-screen'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const username = ref('')
const password = ref('')
const passwordVisible = ref(false)
const loading = ref(false)
const error = ref('')

onMounted(() => {
  document.documentElement.classList.add(LOGIN_SCREEN_CLASS)
})

onUnmounted(() => {
  document.documentElement.classList.remove(LOGIN_SCREEN_CLASS)
})

async function submit() {
  const name = username.value.trim()
  if (!name || !password.value) {
    error.value = '请输入用户名和密码'
    return
  }
  loading.value = true
  error.value = ''
  try {
    await auth.login(name, password.value)
    const requested = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    const target =
      requested && canAccessPath(requested, auth.user?.menus)
        ? requested
        : firstMenuPath(auth.user?.menus)
    await router.replace(target)
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '登录失败'
  } finally {
    loading.value = false
  }
}
</script>

<style>
html.login-screen,
html.login-screen body,
html.login-screen #app {
  background: #f5f5f7;
  color-scheme: light;
}
</style>

<style scoped>
.login {
  --login-bg: #f5f5f7;
  --login-surface: #ffffff;
  --login-surface-2: #fafafc;
  --login-border: #d2d2d7;
  --login-ink: #1d1d1f;
  --login-muted: #6e6e73;
  --login-primary: #007aff;
  --login-link: #0071e3;
  --login-hover: #0a84ff;
  --login-primary-soft: rgba(0, 122, 255, 0.12);
  --login-primary-btn: linear-gradient(180deg, #0a84ff, #007aff);
  --login-on-primary: #ffffff;
  --login-success: #1aa36c;
  --login-danger: #d9545c;
  --login-danger-soft: rgba(217, 84, 92, 0.12);
  --login-glow-primary: rgba(0, 122, 255, 0.1);
  --login-glow-success: rgba(26, 163, 108, 0.08);
  --login-grid-line: rgba(0, 122, 255, 0.06);
  --login-focus-ring: rgba(0, 122, 255, 0.28);
  --login-shadow-card: 0 12px 40px rgba(15, 23, 42, 0.08), 0 2px 8px rgba(15, 23, 42, 0.04);
  --login-shadow-btn: 0 6px 16px rgba(0, 122, 255, 0.28);
  --login-radius-lg: 16px;
  --login-radius-sm: 8px;

  position: relative;
  min-height: 100vh;
  overflow-x: hidden;
  color: var(--login-ink);
  font-family: var(--fp-font);
  background: var(--login-bg);
  -webkit-font-smoothing: antialiased;
}

.login button,
.login input {
  font: inherit;
  color: inherit;
}

.bg {
  position: absolute;
  inset: 0;
  z-index: 0;
  background:
    radial-gradient(900px 480px at 16% -6%, var(--login-glow-primary), transparent 64%),
    radial-gradient(620px 320px at 88% 8%, var(--login-glow-success), transparent 60%),
    radial-gradient(520px 360px at 72% 108%, rgba(0, 122, 255, 0.06), transparent 62%),
    linear-gradient(180deg, #ffffff 0%, #f5f5f7 42%, #f5f5f7 100%);
}

.bg__grid {
  position: absolute;
  inset: -10%;
  background-image:
    linear-gradient(var(--login-grid-line) 1px, transparent 1px),
    linear-gradient(90deg, var(--login-grid-line) 1px, transparent 1px);
  background-size: 48px 48px;
  mask-image: radial-gradient(ellipse 80% 70% at 30% 40%, #000 10%, transparent 72%);
  -webkit-mask-image: radial-gradient(ellipse 80% 70% at 30% 40%, #000 10%, transparent 72%);
  opacity: 0.7;
  animation: login-grid-drift 36s linear infinite;
}

.bg__horizon {
  position: absolute;
  left: -8%;
  right: 36%;
  bottom: 6%;
  height: 28%;
  background:
    linear-gradient(180deg, transparent, rgba(245, 245, 247, 0) 10%, rgba(245, 245, 247, 0.9)),
    repeating-linear-gradient(
      to right,
      transparent 0,
      transparent 46px,
      rgba(0, 122, 255, 0.07) 47px,
      rgba(0, 122, 255, 0.07) 48px
    );
  transform: perspective(600px) rotateX(64deg);
  transform-origin: center top;
  pointer-events: none;
  opacity: 0.4;
}

.bg__orb {
  position: absolute;
  width: 260px;
  height: 260px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(0, 122, 255, 0.1), transparent 68%);
  filter: blur(10px);
  animation: login-orb-pulse 10s ease-in-out infinite;
  pointer-events: none;
}

.bg__orb--a {
  top: 8%;
  left: 38%;
}

.bg__orb--b {
  width: 180px;
  height: 180px;
  right: 28%;
  bottom: 16%;
  background: radial-gradient(circle, rgba(26, 163, 108, 0.08), transparent 68%);
  animation-delay: -4s;
}

@keyframes login-grid-drift {
  from {
    transform: translateY(0);
  }
  to {
    transform: translateY(48px);
  }
}

@keyframes login-orb-pulse {
  0%,
  100% {
    opacity: 0.7;
    transform: scale(1);
  }
  50% {
    opacity: 1;
    transform: scale(1.08);
  }
}

@keyframes login-node-glow {
  0%,
  100% {
    box-shadow: 0 0 0 4px rgba(0, 122, 255, 0.14), 0 6px 16px rgba(0, 122, 255, 0.18);
  }
  50% {
    box-shadow: 0 0 0 6px rgba(0, 122, 255, 0.2), 0 8px 20px rgba(0, 122, 255, 0.24);
  }
}

@keyframes login-spin {
  to {
    transform: rotate(360deg);
  }
}

.shell {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(420px, 0.85fr);
  min-height: 100vh;
  width: 100%;
}

.story {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 40px 64px 48px 72px;
  min-height: 100vh;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand__mark {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: grid;
  place-items: center;
  background: var(--login-primary-btn);
  color: var(--login-on-primary);
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.02em;
  box-shadow: var(--login-shadow-btn);
}

.brand__text {
  font-size: 18px;
  font-weight: 700;
  color: var(--login-ink);
  letter-spacing: 0.01em;
}

.story__body {
  max-width: 560px;
  padding-top: 48px;
}

.eyebrow {
  margin: 0 0 16px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.18em;
  color: var(--login-link);
}

.headline {
  margin: 0 0 16px;
  font-size: 40px;
  font-weight: 700;
  line-height: 1.22;
  letter-spacing: 0.01em;
  color: var(--login-ink);
}

.headline em {
  font-style: normal;
  color: var(--login-link);
}

.lede {
  margin: 0 0 36px;
  font-size: 15px;
  line-height: 1.6;
  color: var(--login-muted);
  max-width: 440px;
}

.points {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: 14px;
}

.points li {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  font-size: 14px;
  color: var(--login-ink);
  line-height: 1.5;
}

.points__dot {
  width: 8px;
  height: 8px;
  margin-top: 6px;
  border-radius: 50%;
  background: var(--login-primary);
  box-shadow: 0 0 0 4px var(--login-primary-soft);
  flex: 0 0 auto;
}

.pipeline {
  max-width: 560px;
  margin-top: 48px;
}

.pipeline__track {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  position: relative;
}

.pipeline__track::before {
  content: "";
  position: absolute;
  left: 12%;
  right: 12%;
  top: 15px;
  height: 1px;
  background: linear-gradient(90deg, #d2d2d7, #007aff, #1aa36c);
}

.pipeline__step {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  position: relative;
  z-index: 1;
}

.pipeline__orb {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: #ffffff;
  border: 1px solid #d2d2d7;
  color: var(--login-muted);
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.06);
}

.pipeline__orb svg {
  display: block;
}

.pipeline__step.is-done .pipeline__orb {
  background: linear-gradient(180deg, #34c759, #1aa36c);
  border-color: transparent;
  color: #ffffff;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.08);
}

.pipeline__step.is-current .pipeline__orb {
  background: linear-gradient(180deg, #0a84ff, #007aff);
  border-color: transparent;
  color: #fff;
  animation: login-node-glow 3.6s ease-in-out infinite;
}

.pipeline__label {
  font-size: 12px;
  color: var(--login-muted);
  letter-spacing: 0.04em;
}

.pipeline__step.is-current .pipeline__label,
.pipeline__step.is-done .pipeline__label {
  color: var(--login-ink);
}

.panel {
  display: grid;
  place-items: center;
  padding: 48px 56px 48px 24px;
}

.card {
  width: min(400px, 100%);
  padding: 36px 32px 28px;
  border: 1px solid var(--login-border);
  border-radius: var(--login-radius-lg);
  background: linear-gradient(180deg, #ffffff, #fafafc);
  box-shadow: var(--login-shadow-card);
}

.card__title {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--login-ink);
}

.card__sub {
  margin: 8px 0 28px;
  font-size: 14px;
  color: var(--login-muted);
}

.field {
  margin-bottom: 18px;
}

.field label {
  display: block;
  margin-bottom: 6px;
  font-size: 13px;
  line-height: 1.2;
  color: var(--login-muted);
}

.field__control {
  position: relative;
}

.field input {
  width: 100%;
  height: 42px;
  padding: 0 14px;
  border: 1px solid var(--login-border);
  border-radius: var(--login-radius-sm);
  background: var(--login-surface);
  color: var(--login-ink);
  outline: none;
  transition:
    border-color 0.18s ease,
    box-shadow 0.18s ease;
}

.field--password input {
  padding-right: 42px;
}

.field input::placeholder {
  color: #86868b;
}

.field input:hover:not(:disabled) {
  border-color: #b0b0b5;
}

.field input:focus {
  border-color: var(--login-primary);
  box-shadow: 0 0 0 3px var(--login-focus-ring);
}

.field input:disabled {
  opacity: 0.72;
}

.toggle-password {
  position: absolute;
  right: 6px;
  top: 50%;
  transform: translateY(-50%);
  width: 32px;
  height: 32px;
  border: 0;
  background: transparent;
  color: var(--login-muted);
  border-radius: 6px;
  cursor: pointer;
  display: grid;
  place-items: center;
}

.toggle-password:hover:not(:disabled) {
  color: var(--login-ink);
  background: rgba(0, 122, 255, 0.08);
}

.toggle-password:disabled {
  cursor: not-allowed;
}

.alert {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 0 0 18px;
  padding: 10px 12px;
  border-radius: var(--login-radius-sm);
  background: var(--login-danger-soft);
  border: 1px solid rgba(217, 84, 92, 0.28);
  color: #c2474e;
  font-size: 13px;
  line-height: 1.45;
}

.alert svg {
  flex: 0 0 auto;
  margin-top: 1px;
  color: var(--login-danger);
}

.submit {
  width: 100%;
  height: 42px;
  margin-top: 4px;
  border: 0;
  border-radius: var(--login-radius-sm);
  background: var(--login-primary-btn);
  color: var(--login-on-primary);
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.04em;
  cursor: pointer;
  box-shadow: var(--login-shadow-btn);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  transition:
    filter 0.18s ease,
    transform 0.18s ease,
    background 0.18s ease;
}

.submit:hover:not(:disabled) {
  background: var(--login-hover);
}

.submit:active:not(:disabled) {
  transform: translateY(1px);
}

.submit:focus-visible {
  outline: none;
  box-shadow: var(--login-shadow-btn), 0 0 0 3px var(--login-focus-ring);
}

.submit:disabled,
.submit.is-loading {
  cursor: not-allowed;
  filter: saturate(0.92) brightness(0.98);
}

.spinner {
  width: 16px;
  height: 16px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: #fff;
  border-radius: 50%;
  animation: login-spin 0.7s linear infinite;
  display: none;
}

.submit.is-loading .spinner {
  display: block;
}

.card__foot {
  margin: 20px 0 0;
  font-size: 12px;
  color: var(--login-muted);
  text-align: center;
}

@media (max-width: 960px) {
  .shell {
    grid-template-columns: 1fr;
  }

  .story {
    min-height: auto;
    padding: 32px 28px 12px;
  }

  .story__body {
    padding-top: 32px;
  }

  .headline {
    font-size: 32px;
  }

  .pipeline {
    margin: 32px 0 8px;
  }

  .bg__horizon {
    display: none;
  }

  .panel {
    padding: 12px 20px 48px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .bg__grid,
  .bg__orb,
  .pipeline__step.is-current .pipeline__orb,
  .spinner {
    animation: none;
  }
}
</style>
