import axios from 'axios';

const TOKEN_KEY = 'token';

export function buildAuthHeader() {
  const token = localStorage.getItem(TOKEN_KEY);
  return token ? { Authorization: `Bearer ${token}` } : {};
}

export function unwrapResult(result) {
  if (result.code === 0) {
    return result.data;
  }
  throw new Error(result.message || '请求失败');
}

export function handleUnauthorized(redirect) {
  localStorage.removeItem(TOKEN_KEY);
  if (typeof redirect === 'function') {
    redirect();
  }
}

// 跳转回调由 main/router 注入，避免 client.js 直接依赖 router（便于测试）
let unauthorizedRedirect = () => {
  window.location.href = '/login';
};

export function setUnauthorizedRedirect(fn) {
  unauthorizedRedirect = fn;
}

const instance = axios.create({ baseURL: '/api', timeout: 30000 });

instance.interceptors.request.use((config) => {
  config.headers = { ...config.headers, ...buildAuthHeader() };
  return config;
});

instance.interceptors.response.use(
  (response) => unwrapResult(response.data),
  (error) => {
    if (error.response && error.response.status === 401) {
      handleUnauthorized(unauthorizedRedirect);
    }
    // 401 已触发跳转登录，这里仍 reject 是有意为之：让调用方的 await 不会静默成功；
    // 跳转后页面卸载，多数 .catch 不会执行，无重复提示问题。
    const msg = error.response?.data?.message || error.message || '网络错误';
    return Promise.reject(new Error(msg));
  },
);

export default instance;
