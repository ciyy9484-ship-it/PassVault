// 平板 / 大屏检测：必须在首帧布局前执行（放 head 里同步加载），否则 popup 窗口会先按 360×580 显示再跳变。
// 扩展页面 CSP 默认禁止内联脚本，所以单独成文件由 <script src> 加载。
try {
  if (navigator.maxTouchPoints > 0 && Math.min(screen.width, screen.height) >= 600) {
    document.documentElement.classList.add('tablet');
  }
} catch (_) {}
