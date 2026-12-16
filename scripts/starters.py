"""Regenerate the five Folio templates with python-docx, openpyxl, python-pptx and PyMuPDF."""
from pathlib import Path
import os, docx, openpyxl, pptx, pymupdf as pdf
from docx.shared import Pt, Inches, RGBColor
from openpyxl.styles import Font, PatternFill, Alignment
from pptx.util import Inches as inch, Pt as pt
from pptx.dml.color import RGBColor as RGB
from pptx.enum.shapes import MSO_SHAPE

os.chdir(Path(__file__).resolve().parents[1]/'app/src/main/assets/templates')
d=docx.Document()
section=d.sections[0]
section.top_margin=section.bottom_margin=Inches(.78)
def para(text,sz,ink='243650',bold=False,space=6):
    p=d.add_paragraph()
    p.paragraph_format.space_before=Pt(space)
    run=p.add_run(text)
    run.font.name='Arial'
    run.font.size=Pt(sz)
    run.bold=bold
    run.font.color.rgb=RGBColor.from_string(ink)
para('TEAM    /    DATE',11,'3165C2',True,0)
para('Meeting notes',32,bold=True)
para('Participants     Add names here',12)
for title,body in [('Purpose','What do we need to decide today?'),('Discussion','Record key points and open questions.'),('Decisions','Summarize what the team agreed to.')]:
    para(title,17,'3165C2',True,16)
    para(body,12)
para('Next steps',17,'3165C2',True,16)
table=d.add_table(rows=4,cols=3)
table.style='Light Shading Accent 1'
for i,t in enumerate(['Action','Owner','Due date']): table.cell(0,i).text=t
d.core_properties.author='Folio'
d.save('meeting.docx')
w=openpyxl.Workbook()
s=w.active
s.title='Budget'
s.sheet_view.showGridLines=False
s.freeze_panes='B5'
for col, size in zip('ABCD',[24,16,16,16]): s.column_dimensions[col].width=size
for i in range(1,18): s.row_dimensions[i].height=25
s.merge_cells('A1:D1')
s['A1']='Monthly budget'
s.row_dimensions[1].height=42
s.merge_cells('A2:D2')
s['A2']='Enter planned and actual expenses. Remaining amounts update automatically.'
for i,head in enumerate(['Category','Planned','Actual','Remaining'],1): s.cell(4,i,head)
for r,label in enumerate(['Housing','Groceries','Transport','Utilities','Health','Education','Leisure','Savings','Other'],5):
    for i,val in enumerate([label,0,0,'=B%d-C%d'%(r,r)],1): s.cell(r,i,val)
s['A14']='Total'
for col in 'BCD': s[col+'14']=f'=SUM({col}5:{col}13)'
for row in s.iter_rows(max_row=14):
    for c in row:
        r=c.row
        bg='10654E' if r in [1,4] else 'C8F5DA' if r==14 else 'EFF8F3' if r%2 else 'FFFFFF'
        c.fill=PatternFill('solid',fgColor=bg)
        c.font=Font(name='Arial',size=20 if r==1 else 10 if r==2 else 11,bold=r in [1,4,14],color='FFFFFF' if r in [1,4] else '155BBA' if c.column in [2,3] and 5<=r<=13 else '123B33')
        c.alignment=Alignment(horizontal='left' if c.column==1 else 'right',vertical='center',indent=1)
        if r>4 and c.column>1:c.number_format='#,##0.00;[Red](#,##0.00);"-"'
w.save('budget.xlsx')
p=pptx.Presentation()
p.slide_width=inch(13.333)
p.slide_height=inch(7.5)
p.core_properties.author='Folio'
for idx,(heading,body) in enumerate([
        ('Project update','Team name     /     Month and year'),
        ('Progress','What changed since the last update?\n\nAdd a result and the number that shows it.'),
        ('Open questions','What could delay the next milestone?\n\nWhat decision would help us move forward?'),
        ('Next steps','01    Action, owner and due date\n\n02    Action, owner and due date')]):
    sl=p.slides.add_slide(p.slide_layouts[6])
    bg=sl.background.fill
    bg.solid()
    bg.fore_color.rgb=RGB.from_string('B34B20' if not idx else 'FFF5EC')
    def text(x,y,t,size,color):
        f=sl.shapes.add_textbox(inch(x),inch(y),inch(8.5),inch(1)).text_frame
        f.word_wrap=True
        f.text=t
        for para in f.paragraphs:
            para.font.name='Arial'
            para.font.bold=size>30
            para.font.color.rgb=RGB.from_string(color)
            para.font.size=pt(size)
    for x,y,r,color in [(8.85,2.35,3.8,'F99257'),(9.9,1.35,2.6,'FFD098')]:
        o=sl.shapes.add_shape(MSO_SHAPE.OVAL,inch(x),inch(y),inch(r),inch(r))
        o.fill.solid()
        o.fill.fore_color.rgb=RGB.from_string(color)
        o.line.fill.background()
    text(.78,.62,'PROJECT     /     0%d'%(idx+1),14,'FFDFC1' if not idx else 'A9471D')
    text(.78,2.45 if not idx else 1.8,heading,55 if not idx else 44,'FFFFFF' if not idx else '642F20')
    text(.78,3.9 if not idx else 3.3,body,21,'FFDFC1' if not idx else '73361C')
p.save('project.pptx')
d=pdf.open()
page=d.new_page(width=595,height=842)
d.save('blank.pdf')
red=(.72,.19,.26)
navy=(.19,.15,.17)
def label(x,y,t,sz=12,ink=red):
    page.insert_text((x,y),t,fontsize=sz,fontname='hebo',color=ink)
def field(name,x,y,w,h,check=False):
    a=pdf.Widget()
    a.field_name=name
    a.rect=pdf.Rect(x,y,x+w,y+h)
    a.field_type=pdf.PDF_WIDGET_TYPE_CHECKBOX if check else pdf.PDF_WIDGET_TYPE_TEXT
    a.text_fontsize=12
    a.border_color=red if check else (.88,.83,.84)
    a.border_width=1
    if h>45:a.field_flags=4096
    page.add_widget(a)
label(45,65,'Daily planner',30,navy)
label(353,39,'DATE',10)
field('Date',353,47,192,24)
label(45,121,'PRIORITIES')
for i in range(3):
    y=137+38*i
    field('PriorityDone%d'%i,45,y+4,18,18,True)
    field('Priority%d'%i,77,y,468,26)
label(45,300,'SCHEDULE')
for i in range(8):
    y=316+35*i
    field('Time%d'%i,45,y,92,24)
    field('Activity%d'%i,149,y,396,24)
label(45,644,'NOTES FOR TOMORROW')
field('Notes',45,660,500,131)
d.save('planner.pdf',garbage=3,deflate=True)
