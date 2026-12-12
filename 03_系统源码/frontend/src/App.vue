<template>
  <router-view />
</template>

<style>
/* body 的字体/底色统一由 theme.css 的令牌控制，这里不再硬编码覆盖。 */

/*
 * Chrome / Edge 的自动填充会给 input 强行加浅蓝底（-webkit-autofill），
 * 与页面配色冲突且无法用普通 background 覆盖。
 * 这里用大范围内阴影盖住自动填充底色，并固定文字颜色；
 * transition 设成超长时间，避免浏览器在动画结束时把底色闪回来。
 */
input:-webkit-autofill,
input:-webkit-autofill:hover,
input:-webkit-autofill:focus,
input:-webkit-autofill:active,
.el-input__inner:-webkit-autofill,
.el-input__inner:-webkit-autofill:hover,
.el-input__inner:-webkit-autofill:focus,
.el-input__inner:-webkit-autofill:active {
  -webkit-text-fill-color: #303133 !important;
  -webkit-box-shadow: 0 0 0 1000px #fff inset !important;
  box-shadow: 0 0 0 1000px #fff inset !important;
  caret-color: #303133;
  transition: background-color 9999s ease-out 0s;
}
</style>
