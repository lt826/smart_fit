<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import AuthShell from '@/components/AuthShell.vue'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const formRef = ref()
const loading = ref(false)
const form = reactive({
  username: route.query.username ? String(route.query.username) : '',
  password: '',
})
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

const demoAccounts = [
  { label: '管理员', username: 'admin' },
  { label: '教练', username: 'coach_wang' },
  { label: '会员', username: 'member_li' },
]

function fillDemo(username) {
  form.username = username
  form.password = '123456'
}

async function handleLogin() {
  await formRef.value.validate()
  loading.value = true
  try {
    await userStore.login(form)
    ElMessage.success('登录成功')
    router.push('/home')
  } catch {
    // 错误提示已由 axios 拦截器统一弹出
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <AuthShell>
    <div class="login-box">
      <h2 class="form-title">欢迎回来</h2>
      <p class="form-subtitle">登录智练健身，继续你的训练计划</p>

      <el-form ref="formRef" :model="form" :rules="rules" size="large" @keyup.enter="handleLogin">
        <el-form-item prop="username">
          <el-input v-model="form.username" placeholder="用户名" :prefix-icon="User" clearable />
        </el-form-item>
        <el-form-item prop="password">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="密码"
            :prefix-icon="Lock"
            show-password
          />
        </el-form-item>
        <el-button type="primary" class="submit-btn" :loading="loading" @click="handleLogin">
          登 录
        </el-button>
      </el-form>

      <div class="to-register">
        还没有账号？
        <router-link to="/register">立即注册</router-link>
      </div>

      <div class="demo-strip">
        <span class="demo-label">演示账号</span>
        <button v-for="acc in demoAccounts" :key="acc.username" class="demo-chip" type="button" @click="fillDemo(acc.username)">
          {{ acc.label }}
        </button>
      </div>
    </div>
  </AuthShell>
</template>

<style scoped>
.login-box {
  width: 360px;
}

.form-title {
  font-size: 26px;
  font-weight: 800;
  color: #f2f4f7;
  letter-spacing: 1px;
}

.form-subtitle {
  margin: 8px 0 28px;
  font-size: 13.5px;
  color: #9aa3b2;
}

.submit-btn {
  width: 100%;
  margin-top: 4px;
  font-weight: 600;
  letter-spacing: 4px;
}

.to-register {
  margin-top: 18px;
  text-align: center;
  font-size: 13px;
  color: #9aa3b2;
}

.to-register a {
  color: #ff8f6f;
  text-decoration: none;
}

.demo-strip {
  margin-top: 40px;
  padding-top: 16px;
  border-top: 1px dashed rgba(255, 255, 255, 0.18);
  display: flex;
  align-items: center;
  gap: 8px;
}

.demo-label {
  font-size: 12px;
  color: #9aa3b2;
}

.demo-chip {
  border: 1px solid rgba(255, 255, 255, 0.25);
  background: rgba(255, 255, 255, 0.06);
  border-radius: 999px;
  padding: 3px 12px;
  font-size: 12px;
  color: #c6cbd4;
  cursor: pointer;
  transition: all 0.15s;
}

.demo-chip:hover {
  border-color: var(--sf-accent);
  color: #ff8f6f;
}
</style>
