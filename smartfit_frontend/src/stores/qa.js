import { defineStore } from 'pinia'

/**
 * 智能问答会话store:
 * - 当前会话实时落localStorage(按用户名分桶),切页/刷新不丢
 * - 退出登录(或手动新建对话)时归档进历史列表(最多20个会话)
 */
const GREETING = {
  role: 'ai',
  text: '您好，我是智练健身助手。可以问我场馆规则、课程安排、健身知识等问题，回答会附上引用来源。',
}

const curKey = u => `sf_qa_current_${u}`
const histKey = u => `sf_qa_history_${u}`

export const useQaStore = defineStore('qa', {
  state: () => ({
    username: '',
    current: [],
    history: [],
    viewingId: null, // 非null=正在查看历史会话
  }),
  getters: {
    viewing: s => s.history.find(h => h.id === s.viewingId) || null,
    displayMessages: s =>
      s.viewingId ? (s.history.find(h => h.id === s.viewingId)?.messages || []) : s.current,
    canAsk: s => !s.viewingId,
  },
  actions: {
    init(username) {
      this.username = username || 'guest'
      try {
        this.current = JSON.parse(localStorage.getItem(curKey(this.username)) || '[]')
        this.history = JSON.parse(localStorage.getItem(histKey(this.username)) || '[]')
      } catch {
        this.current = []
        this.history = []
      }
      if (!Array.isArray(this.current) || !this.current.length) {
        this.current = [{ ...GREETING }]
      }
      this.viewingId = null
      this.persist()
    },
    push(msg) {
      this.current.push(msg)
      this.persist()
    },
    persist() {
      if (!this.username) return
      try {
        localStorage.setItem(curKey(this.username), JSON.stringify(this.current))
      } catch { /* 存储满等异常忽略 */ }
    },
    persistHistory() {
      try {
        localStorage.setItem(histKey(this.username), JSON.stringify(this.history))
      } catch { /* ignore */ }
    },
    /** 归档:把有实际提问的当前会话存入历史(退出登录/新建对话时调用) */
    archive() {
      const asked = this.current.filter(m => m.role === 'user')
      if (!asked.length || !this.username) return
      this.history.unshift({
        id: Date.now(),
        title: asked[0].text.slice(0, 24),
        time: new Date().toLocaleString('zh-CN', { hour12: false }),
        count: asked.length,
        messages: [...this.current],
      })
      this.history = this.history.slice(0, 20)
      this.persistHistory()
      this.resetCurrent()
    },
    resetCurrent() {
      this.current = [{ ...GREETING }]
      this.persist()
    },
    newChat() {
      this.archive()
      this.viewingId = null
    },
    openHistory(id) {
      this.viewingId = id
    },
    backToCurrent() {
      this.viewingId = null
    },
    removeHistory(id) {
      this.history = this.history.filter(h => h.id !== id)
      if (this.viewingId === id) this.viewingId = null
      this.persistHistory()
    },
    clearHistory() {
      this.history = []
      this.viewingId = null
      this.persistHistory()
    },
  },
})
