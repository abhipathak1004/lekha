//! A graph fix the Meteor Lake NPU needs.
//!
//! The NPU plugin miscompiles `BitwiseNot` on a boolean tensor, which turns the
//! encoder's attention mask all-true and yields empty transcripts (reported and
//! worked around in FluidInference/eddy-audio). `LogicalNot` means the same for
//! booleans and compiles correctly, so the IR XML is rewritten before loading.

/// Replace boolean `BitwiseNot` layers with `LogicalNot`. Returns the new XML and
/// the number of layers changed.
pub fn patch_bitwise_not(xml: &str) -> (String, usize) {
    const OPEN: &str = "<layer ";
    const CLOSE: &str = "</layer>";
    let mut out = String::with_capacity(xml.len());
    let mut rest = xml;
    let mut changed = 0;

    while let Some(start) = rest.find(OPEN) {
        out.push_str(&rest[..start]);
        rest = &rest[start..];
        let Some(tag_end) = rest.find('>') else { break };
        let tag = &rest[..=tag_end];
        if tag.ends_with("/>") || !tag.contains(r#"type="BitwiseNot""#) {
            out.push_str(tag);
            rest = &rest[tag_end + 1..];
            continue;
        }
        let Some(end) = rest.find(CLOSE) else { break };
        let body = &rest[tag_end + 1..end];
        let inputs = body.split("</input>").next().unwrap_or_default();
        if inputs.contains(r#"precision="BOOL""#) {
            out.push_str(
                &tag.replace(r#"type="BitwiseNot""#, r#"type="LogicalNot""#)
                    .replace(r#"version="opset13""#, r#"version="opset1""#),
            );
            changed += 1;
        } else {
            out.push_str(tag);
        }
        rest = &rest[tag_end + 1..];
    }
    out.push_str(rest);
    (out, changed)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn layer(precision: &str) -> String {
        format!(
            "<layer id=\"1\" name=\"n\" type=\"BitwiseNot\" version=\"opset13\">\n\
             <input><port id=\"0\" precision=\"{precision}\"/></input>\n</layer>"
        )
    }

    #[test]
    fn rewrites_boolean_layers_only() {
        let other = "<layer id=\"0\" type=\"Add\" version=\"opset1\"></layer>";
        let xml = format!("<net>{other}{}{}</net>", layer("BOOL"), layer("I32"));
        let (patched, changed) = patch_bitwise_not(&xml);
        assert_eq!(changed, 1);
        assert_eq!(patched.matches("LogicalNot").count(), 1);
        assert_eq!(patched.matches("BitwiseNot").count(), 1);
        assert!(patched.contains("type=\"LogicalNot\" version=\"opset1\""));
        assert!(patched.starts_with(&format!("<net>{other}")));
        assert!(patched.ends_with("</net>"));
    }

    #[test]
    fn leaves_other_xml_untouched() {
        let xml = "<net><layers><layer id=\"0\" type=\"Add\"></layer></layers></net>";
        assert_eq!(patch_bitwise_not(xml), (xml.to_string(), 0));
    }
}
