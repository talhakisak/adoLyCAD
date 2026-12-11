//! Talha CAD's first independent geometry/metraj core.
//! DWG decoding is deliberately kept separate: decoded entities are normalized
//! into these primitives before rendering or quantity takeoff.

use std::f64::consts::PI;

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Point2 {
    pub x: f64,
    pub y: f64,
}

impl Point2 {
    pub fn distance(self, other: Self) -> f64 {
        (self.x - other.x).hypot(self.y - other.y)
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct Vertex {
    pub point: Point2,
    /// DXF/DWG polyline bulge: tan(included_angle / 4). Zero means straight.
    pub bulge: f64,
}

#[derive(Debug, Clone, PartialEq)]
pub enum Geometry2D {
    Line { start: Point2, end: Point2 },
    Circle { center: Point2, radius: f64 },
    Arc { center: Point2, radius: f64, start_angle: f64, end_angle: f64, clockwise: bool },
    Polyline { vertices: Vec<Vertex>, closed: bool },
}

#[derive(Debug, Clone, PartialEq)]
pub struct CadEntity {
    pub handle: Option<String>,
    pub layer: String,
    pub geometry: Geometry2D,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Measurement {
    /// Length in drawing units.
    pub length: f64,
    /// Area in square drawing units; None for open or non-area geometry.
    pub area: Option<f64>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum GeometryError {
    InvalidRadius,
    InvalidGeometry,
    TooFewVertices,
}

impl Geometry2D {
    pub fn measure(&self) -> Result<Measurement, GeometryError> {
        match self {
            Self::Line { start, end } => Ok(Measurement {
                length: start.distance(*end),
                area: None,
            }),
            Self::Circle { radius, .. } => {
                validate_radius(*radius)?;
                Ok(Measurement { length: 2.0 * PI * radius, area: Some(PI * radius * radius) })
            }
            Self::Arc { radius, start_angle, end_angle, clockwise, .. } => {
                validate_radius(*radius)?;
                let sweep = normalized_sweep(*start_angle, *end_angle, *clockwise);
                Ok(Measurement { length: radius * sweep.abs(), area: None })
            }
            Self::Polyline { vertices, closed } => {
                if vertices.len() < 2 { return Err(GeometryError::TooFewVertices); }
                let segment_count = if *closed { vertices.len() } else { vertices.len() - 1 };
                let mut length = 0.0;
                let mut twice_area = 0.0;
                for i in 0..segment_count {
                    let a = &vertices[i];
                    let b = &vertices[(i + 1) % vertices.len()];
                    let chord = a.point.distance(b.point);
                    length += bulge_length(chord, a.bulge);
                    if *closed {
                        twice_area += a.point.x * b.point.y - b.point.x * a.point.y;
                        twice_area += bulge_area_correction(chord, a.bulge);
                    }
                }
                Ok(Measurement {
                    length,
                    area: if *closed { Some(twice_area.abs() * 0.5) } else { None },
                })
            }
        }
    }
}

fn validate_radius(radius: f64) -> Result<(), GeometryError> {
    if !radius.is_finite() || radius <= 0.0 { Err(GeometryError::InvalidRadius) } else { Ok(()) }
}

fn normalized_sweep(start: f64, end: f64, clockwise: bool) -> f64 {
    let tau = 2.0 * PI;
    let mut sweep = (end - start).rem_euclid(tau);
    if clockwise {
        if sweep == 0.0 { sweep = -tau; } else { sweep -= tau; }
    }
    sweep
}

fn bulge_length(chord: f64, bulge: f64) -> f64 {
    if bulge.abs() < f64::EPSILON { return chord; }
    let theta = 4.0 * bulge.atan();
    let radius = chord * (1.0 + bulge * bulge) / (4.0 * bulge.abs());
    radius * theta.abs()
}

fn bulge_area_correction(chord: f64, bulge: f64) -> f64 {
    if bulge.abs() < f64::EPSILON { return 0.0; }
    let theta = 4.0 * bulge.atan();
    let radius = chord * (1.0 + bulge * bulge) / (4.0 * bulge.abs());
    radius * radius * (theta - theta.sin())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn p(x: f64, y: f64) -> Point2 { Point2 { x, y } }

    #[test]
    fn line_length_is_euclidean() {
        let m = Geometry2D::Line { start: p(0.0, 0.0), end: p(3.0, 4.0) }.measure().unwrap();
        assert!((m.length - 5.0).abs() < 1e-10);
        assert_eq!(m.area, None);
    }

    #[test]
    fn circle_length_and_area() {
        let m = Geometry2D::Circle { center: p(0.0, 0.0), radius: 2.0 }.measure().unwrap();
        assert!((m.length - 4.0 * PI).abs() < 1e-10);
        assert!((m.area.unwrap() - 4.0 * PI).abs() < 1e-10);
    }

    #[test]
    fn quarter_circle_arc_length() {
        let m = Geometry2D::Arc {
            center: p(0.0, 0.0), radius: 2.0,
            start_angle: 0.0, end_angle: PI / 2.0, clockwise: false,
        }.measure().unwrap();
        assert!((m.length - PI).abs() < 1e-10);
    }

    #[test]
    fn closed_square_perimeter_and_area() {
        let vertices = vec![
            Vertex { point: p(0.0, 0.0), bulge: 0.0 },
            Vertex { point: p(2.0, 0.0), bulge: 0.0 },
            Vertex { point: p(2.0, 2.0), bulge: 0.0 },
            Vertex { point: p(0.0, 2.0), bulge: 0.0 },
        ];
        let m = Geometry2D::Polyline { vertices, closed: true }.measure().unwrap();
        assert!((m.length - 8.0).abs() < 1e-10);
        assert!((m.area.unwrap() - 4.0).abs() < 1e-10);
    }

    #[test]
    fn semicircle_bulge_is_measured_as_arc() {
        let vertices = vec![
            Vertex { point: p(-1.0, 0.0), bulge: 1.0 },
            Vertex { point: p(1.0, 0.0), bulge: 0.0 },
        ];
        let m = Geometry2D::Polyline { vertices, closed: false }.measure().unwrap();
        assert!((m.length - PI).abs() < 1e-10);
    }
}


/// Read a native DWG file and return the number of decoded model entities.
/// This is the first DWG-reader adapter; Android rendering and per-entity
/// normalization are separate steps and are not implied by this count.
pub fn read_dwg_entity_count(path: impl AsRef<std::path::Path>) -> Result<usize, String> {
    let mut reader = acadrust::DwgReader::from_file(path.as_ref())
        .map_err(|e| format!("DWG open failed: {e}"))?;
    let document = reader.read()
        .map_err(|e| format!("DWG decode failed: {e}"))?;
    Ok(document.entities().count())
}
