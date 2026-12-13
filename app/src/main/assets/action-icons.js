(function () {
  'use strict';
  function set(button, glyph, label) {
    button.dataset.glyph = glyph;
    button.title = label;
    button.setAttribute('aria-label', label);
    button.textContent = '';
  }
  window.ActionIcons = { set };

  // Listen only to authored action buttons, including those in the knowledge shadow root.
  let press, heldButton, tip, dismissTimer;
  const control = event => event.composedPath().find(node =>
    node instanceof HTMLButtonElement && (node.hasAttribute('data-glyph') || node.hasAttribute('data-icon-hint')));
  function endPress() {
    if (press) clearTimeout(press.timer);
    press = null;
  }
  function dismiss() {
    tip?.remove();
    tip = null;
    clearTimeout(dismissTimer);
  }
  document.addEventListener('pointerdown', event => {
    endPress();
    dismiss();
    heldButton = null;
    const button = control(event);
    if (!button || !event.isPrimary || event.pointerType === 'mouse') return;
    const label = button.getAttribute('aria-label') || button.querySelector('.action-caption')?.textContent || button.title;
    if (!label) return;
    press = { id: event.pointerId, x: event.clientX, y: event.clientY };
    press.timer = setTimeout(() => {
      if (!button.isConnected) return;
      heldButton = button;
      tip = document.createElement('div');
      tip.className = 'action-icon-tip';
      tip.setAttribute('aria-hidden', 'true');
      tip.textContent = label;
      (button.closest('dialog[open]') || document.body).append(tip);
      const r = button.getBoundingClientRect();
      tip.style.left = Math.max(8, Math.min(innerWidth - tip.offsetWidth - 8, r.x + (r.width - tip.offsetWidth) / 2)) + 'px';
      tip.style.top = (r.top >= tip.offsetHeight + 12 ? r.top - tip.offsetHeight - 6 : r.bottom + 6) + 'px';
      dismissTimer = setTimeout(dismiss, 2200);
    }, 520);
  }, true);
  document.addEventListener('pointermove', event => {
    if (press?.id === event.pointerId && Math.hypot(event.clientX - press.x, event.clientY - press.y) > 8) endPress();
  }, true);
  for (const type of ['pointerup', 'pointercancel']) document.addEventListener(type, endPress, true);
  document.addEventListener('contextmenu', event => {
    if (press && control(event)) event.preventDefault();
  }, true);
  document.addEventListener('click', event => {
    if (heldButton && event.detail && heldButton === control(event)) {
      event.preventDefault();
      event.stopImmediatePropagation();
    }
    heldButton = null;
  }, true);
})();
