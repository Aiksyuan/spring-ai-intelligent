import { beforeEach } from 'vitest';

// localStorage 经 --localstorage-file 持久化到文件，跨测试文件/run 共享。
// 全局 beforeEach 清空，避免某个测试漏写 clear 导致的跨文件污染与 flaky。
beforeEach(() => {
  localStorage.clear();
});
