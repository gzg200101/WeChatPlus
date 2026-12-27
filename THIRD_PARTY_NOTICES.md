This project includes an adapted implementation of the per-message timestamp overlay approach from:

- ZilinVchat, Copyright (c) 2026 zilin
- Source project: https://github.com/zilinhero/ZilinVchat
- License: MIT

MIT License

Copyright (c) 2026 zilin

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.


This branch also contains an adapted image-path resolution implementation based on WCX:

- WCX, https://github.com/newonethings/wcx-fixed
- Relevant upstream components: `WeChatImageApi` and `WeChatInternalServices`
- License: GNU General Public License v3.0 (GPL-3.0)
- Adapted file: `app/src/main/java/com/gzg200101/wechatplus/ChatImagePathResolver.java`
- The WeChatPlus adaptation adds a service-container fallback and WCX-compatible VFS stream lookup.
- Full license text: `THIRD_PARTY_LICENSES/WCX-GPL-3.0.txt`
