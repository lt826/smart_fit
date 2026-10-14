<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Avatar, Iphone, Lock, User } from '@element-plus/icons-vue'
import AuthShell from '@/components/AuthShell.vue'
import { register } from '@/api/auth'

const router = useRouter()

const formRef = ref()
const loading = ref(false)
const form = reactive({
  username: '',
  password: '',
  confirmPassword: '',
  phone: '',
  nickname: '',
})

// 校验规则与后端 RegisterRequest 注解保持一致
const rules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 50, message: '用户名长度需在3-50之间', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]+$/, message: '仅限字母、数字、下划线', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度需在6-32之间', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_, value, callback) =>
        value === form.password ? callback() : callback(new Error('两次输入的密码不一致')),
      trigger: 'blur',
    },
  ],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' },
  ],
  nickname: [
    { required: true, message: '请输入昵称', trigger: 'blur' },
    { max: 50, message: '昵称最长50个字符', trigger: 'blur' },
  ],
}

async function handleRegister() {
  await formRef.value.validate()
  loading.value = true
  try {
    await register({
      username: form.username,
      password: form.password,
      phone: form.phone,
      nickname: form.nickname,
    })
    ElMessage.success('注册成功，请登录')
    // 用户名带给登录页预填
    router.push({ path: '/login', query: { username: form.username } })
  } catch {
    // 业务错误(用户名/手机号已存在)由 axios 拦截器统一弹出
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <AuthShell>
    <div class="register-box">
      <h2 class="form-title">创建账号</h2>
      <p class="form-subtitle">注册即成为普通会员，升级VIP解锁更多权益</p>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        size="large"
        @keyup.enter="handleRegister"
      >
        <el-form-item prop="username">
          <el-input v-model="form.username" placeholder="用户名（3-50位字母、数字、下划线）" :prefix-icon="User" clearable />
        </el-form-item>
        <el-form-item prop="nickname">
          <el-input v-model="form.nickname" placeholder="昵称" :prefix-icon="Avatar" clearable />
        </el-form-item>
        <el-form-item prop="phone">
          <el-input v-model="form.phone" placeholder="手机号（用于登录与通知）" :prefix-icon="Iphone" maxlength="11" clearable />
        </el-form-item>
        <el-form-item prop="password">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="密码（6-32位）"
            :prefix-icon="Lock"
            show-password
          />
        </el-form-item>
        <el-form-item prop="confirmPassword">
          <el-input
            v-model="form.confirmPassword"
            type="password"
            placeholder="确认密码"
            :prefix-icon="Lock"
            show-password
          />
        </el-form-item>
        <el-button type="primary" class="submit-btn" :loading="loading" @click="handleRegister">
          注 册
        </el-button>
      </el-form>

      <div class="to-login">
        已有账号？
        <router-link to="/login">去登录</router-link>
      </div>
    </div>
  </AuthShell>
</template>

<style scoped>
.register-box {
  width: 380px;
}

.form-title {
  font-size: 26px;
  font-weight: 800;
  color: #f2f4f7;
  letter-spacing: 1px;
}

.form-subtitle {
  margin: 8px 0 24px;
  font-size: 13.5px;
  color: #9aa3b2;
}

.submit-btn {
  width: 100%;
  margin-top: 4px;
  font-weight: 600;
  letter-spacing: 4px;
}

.to-login {
  margin-top: 18px;
  text-align: center;
  font-size: 13px;
  color: #9aa3b2;
}

.to-login a {
  color: #ff8f6f;
  text-decoration: none;
}
</style>
