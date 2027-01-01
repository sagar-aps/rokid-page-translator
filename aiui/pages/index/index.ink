<script def>
{
  "navigationBarTitleText": "Translate This Page",
  "description": "Starts the Page Translator app on its capture screen."
}
</script>

<script setup>
// Must match PORT and the header in VoiceStart.kt.
const URL = 'http://127.0.0.1:38471/open';
const TRIES = 3;
const HELP = 'Open Page Translator once, and in its menu turn on "Voice start". Then try again. ' +
  'This is also needed after restarting the glasses.';

export default {
  data: { title: 'Opening Page Translator…', help: '' },

  onLoad() {
    this.ask(1);
  },

  // Page Translator now covers this page: leave, so that closing it does not lead back here.
  onHide() {
    if (this.opened) this.leave();
  },

  ask(attempt) {
    const retry = () => {
      if (attempt < TRIES) setTimeout(() => this.ask(attempt + 1), 500);
      else this.setData({ title: 'Page Translator did not answer', help: HELP });
    };
    wx.request({
      url: URL,
      method: 'GET',
      header: { 'X-Page-Translator': 'open' },
      timeout: 2000,
      success: (res) => {
        if (res.statusCode !== 200) return retry();
        this.opened = true;
        const answer = typeof res.data === 'string' ? JSON.parse(res.data) : res.data;
        // Still visible after a while: Android did not let Page Translator open itself.
        this.timer = setTimeout(() => this.setData({
          title: 'Page Translator could not open',
          help: 'In its menu, turn "Voice start" off and on, and allow it to display over other apps.',
        }), answer.allowed ? 4000 : 500);
      },
      fail: retry,
    });
  },

  // On the glasses a full-screen page first shrinks to a card, and only a card can be closed.
  leave() {
    clearTimeout(this.timer);
    wx.exitMiniProgram({ complete: () => setTimeout(() => window.close(), 700) });
  },

  onUnload() {
    clearTimeout(this.timer);
  },
};
</script>

<page>
  <view class="screen">
    <text class="title">{{ title }}</text>
    <text class="help">{{ help }}</text>
  </view>
</page>

<style>
.screen { display: flex; flex-direction: column; gap: 16px; padding: 24px; }
.title { font-size: 22px; color: #40ff5e; }
.help { font-size: 18px; color: #40ff5e; }
</style>
