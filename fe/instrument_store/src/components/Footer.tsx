export const Footer = () => {
  return (
    <footer className="bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-50 font-noto-serif text-sm tracking-wide w-full mt-24 border-t border-slate-200 dark:border-slate-800">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-16 py-10 md:py-12 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-10 md:gap-12">
        <div className="col-span-1 md:col-span-1">
          <span className="text-xl font-semibold text-slate-900 dark:text-slate-50 flex items-center gap-3 mb-6">
            <img src="/duy-nguyen.png" alt="" width="64" height="64" className="rounded-full" loading="lazy" />
            Duy Nguyễn
          </span>
          <p className="text-slate-600 dark:text-slate-400 leading-relaxed mb-6">
            Đánh thức linh hồn âm thanh bằng công nghệ hiện đại và nghệ thuật chế tác thủ công bằng tình yêu và sự tần tụy </p>
          <div className="flex gap-4">
            <span className="material-symbols-outlined text-xl text-slate-400 hover:text-amber-600 cursor-pointer transition-colors">
              share
            </span>
            <span className="material-symbols-outlined text-xl text-slate-400 hover:text-amber-600 cursor-pointer transition-colors">
              public
            </span>
            <span className="material-symbols-outlined text-xl text-slate-400 hover:text-amber-600 cursor-pointer transition-colors">
              mail
            </span>
          </div>
        </div>

        <div>
          <h3 className="font-semibold text-slate-900 dark:text-slate-50 mb-4">Di sản</h3>
          <ul className="space-y-3">
            <li>
              <a href="#" className="text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200 transition-colors">
                Chế tác thủ công
              </a>
            </li>
            <li>
              <a href="#" className="text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200 transition-colors">
                Showroom
              </a>
            </li>
          </ul>
        </div>

        <div>
          <h3 className="font-semibold text-slate-900 dark:text-slate-50 mb-4">Hỗ trợ</h3>
          <ul className="space-y-3">
            <li>
              <a href="#" className="text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200 transition-colors">
                Hỗ trợ
              </a>
            </li>
            <li>
              <a href="#" className="text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200 transition-colors">
                Bản tin
              </a>
            </li>
          </ul>
        </div>

        <div>
          <h3 className="font-semibold text-slate-900 dark:text-slate-50 mb-4">Pháp lý</h3>
          <ul className="space-y-3">
            <li>
              <a href="#" className="text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200 transition-colors">
                Quyền riêng tư
              </a>
            </li>
            <li>
              <a href="#" className="text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200 transition-colors">
                Điều khoản
              </a>
            </li>
          </ul>
        </div>
      </div>
    </footer>
  );
};
