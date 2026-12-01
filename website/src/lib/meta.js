const ORIGIN = 'https://exhale.ozyern.me'

const setAttr = (selector, attr, value) => {
  const node = document.head.querySelector(selector)
  if (node) node.setAttribute(attr, value)
}

/** Update document title, canonical URL, Open Graph and Twitter card metadata on route transitions. */
export function updateHeadMeta({ title, description, path, type = 'website' }) {
  document.title = title
  const url = `${ORIGIN}${path}`
  setAttr('meta[name="description"]', 'content', description)
  setAttr('meta[property="og:type"]', 'content', type)
  setAttr('meta[property="og:title"]', 'content', title)
  setAttr('meta[property="og:description"]', 'content', description)
  setAttr('meta[property="og:url"]', 'content', url)
  setAttr('meta[name="twitter:url"]', 'content', url)
  setAttr('meta[name="twitter:title"]', 'content', title)
  setAttr('meta[name="twitter:description"]', 'content', description)
  setAttr('link[rel="canonical"]', 'href', url)
}
