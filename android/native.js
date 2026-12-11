(() => {
  if (!window.PDFixAndroid) return;
  window.pdfixOpenIncoming = async name => {
    try {
      const parts = (window.pdfixIncoming || []).map(s => Uint8Array.from(atob(s), c => c.charCodeAt(0)));
      const bytes = new Uint8Array(parts.reduce((n,p) => n+p.length,0));
      let offset = 0;
      for (const p of parts) { bytes.set(p,offset); offset += p.length; }
      window.pdfixIncoming = [];
      await loadPdfBuffer(bytes,name);
      switchTab('edit',document.querySelector('nav.bottom-nav button'));
    } catch (e) { alert('Cannot open PDF: '+e.message); }
  };
  window.downloadBlob = (bytes, filename, mime) => {
    const blob = new Blob([bytes],{type:mime});
    const reader = new FileReader();
    reader.onload = () => PDFixAndroid.saveFile(filename,mime,reader.result.split(',')[1]);
    reader.onerror = () => alert('Could not prepare file');
    reader.readAsDataURL(blob);
  };
  document.getElementById('pdfToImgBtn').onclick = () => {
    document.getElementById('pdfCanvas').toBlob(blob => {
      if(blob) downloadBlob(blob,'page_'+currentPage+'.png','image/png');
    },'image/png');
  };
})();
