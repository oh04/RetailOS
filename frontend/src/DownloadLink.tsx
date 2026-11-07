import type {AnchorHTMLAttributes} from 'react'
export default function DownloadLink({label,text='CSV',...props}:AnchorHTMLAttributes<HTMLAnchorElement>&{label:string;text?:string}){
 return <a {...props} className="download-action" aria-label={label} title={label}><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M12 3v12m-4-4 4 4 4-4M4 16v4h16v-4"/></svg><span>{text}</span></a>
}
